package afield.ai.conversation

import afield.ai.tools.ToolExecutionContext
import afield.document.graph.Box
import afield.document.graph.isTrue
import afield.ui.output.OutputAreaNote
import afield.ui.output.outputAreaNotes

/**
 * The output areas of this document that describe themselves ([OutputAreaNote]), one line each, for
 * the start of a turn: what each shows now, the tools this turn has that read or act on it, and a
 * Kotlin expression for where none does. The focused box's panels come first. On 2026-11-30 an agent
 * asked about a `web(...)` page knew only the address in the box's code, not the page the person had
 * browsed to, nor that there was a page to read at all.
 *
 * [available] says whether this turn is offered a tool; a line never names one it is not.
 * [deferred] gives the namespace a tool must be loaded from with `DescribeToolsRequest`, or null when
 * its schema is already in the turn.
 */
internal fun outputAreaContext(
    ctx: ToolExecutionContext, deferred: (String) -> String? = { null }, available: (String) -> Boolean,
): ContextFragment? {
    val info = ctx.fieldGraph?.info ?: return null
    val focus = ctx.focus?.box
    val boxes = (info.boxes.values.toList() + info.root).filter { !it.getPropertyRaw("_tombstone").isTrue() }
        .sortedWith(compareBy<Box>({ it !== focus }, { it.name }))
    val lines = mutableListOf<String>()
    var more = 0
    var chars = 0
    for (box in boxes) for ((channel, note) in outputAreaNotes(box)) {
        val line = outputAreaLine(box, channel, note, available, deferred)
        if (lines.size >= MAX_LINES || chars + line.length > MAX_CHARS) { more++; continue }
        lines += line
        chars += line.length
    }
    if (lines.isEmpty()) return null
    val text = "\n\nOutput areas showing now (as this turn starts" + (if (focus != null) "; the current box's first" else "") + "):\n" +
        lines.joinToString("\n") + (if (more > 0) "\n- … and $more more" else "")
    return ContextFragment("document.output-areas", text, stability = Stability.VOLATILE)
}

/** One output area's line: `- 'Box' / channel: what it shows. Tools: …. Code: …`. */
internal fun outputAreaLine(
    box: Box, channel: String, note: OutputAreaNote, available: (String) -> Boolean, deferred: (String) -> String? = { null },
): String = buildString {
    val name = box.name.ifBlank { box.id }
    append("- '").append(name).append("' / ").append(channel).append(": ").append(note.text.trim().trimEnd('.')).append('.')
    val tools = note.tools.filter { available(toolName(it)) }
    if (tools.isNotEmpty()) append(" Tools: ").append(tools.joinToString()).append('.')
    val toLoad = tools.mapNotNull { deferred(toolName(it)) }.distinct()
    if (toLoad.isNotEmpty()) append(" Load ").append(if (tools.size == 1) "it" else "deferred ones")
        .append(" with DescribeToolsRequest(namespace = ").append(toLoad.joinToString(" / ") { "`$it`" }).append(").")
    if (note.code.isNotBlank() && available(EVALUATE_KOTLIN)) {
        append(" Code: $EVALUATE_KOTLIN(target = '").append(name).append("', `").append(note.code).append("`).")
    }
}

/** The tool a note's entry names: `"Inspect (what for)"` is `Inspect`. */
private fun toolName(entry: String) = entry.substringBefore(' ').substringBefore('(')

private const val EVALUATE_KOTLIN = "EvaluateKotlinExpressionRequest"
private const val MAX_LINES = 16
private const val MAX_CHARS = 4000
