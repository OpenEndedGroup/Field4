package afield.lang.logo

import afield.ui.escapeHtmlText

/**
 * The `program` panel of a Logo box: the procedure being run with the word it has got to lit, the calls
 * that led there with their inputs, and the value every variable has now.
 */

private const val MOST_CALLS = 14
private const val MOST_PROGRAMS = 6
private const val MOST_LINES = 34

/** The panel for [logo]; [program] is the box's text, starting on [programLine], shown when no procedure is running. */
internal fun logoStackHtml(logo: LogoInterpreter, program: String, programLine: Int): String {
    val running = logo.processes.ifEmpty { logo.crashed }
    val sb = StringBuilder()
    sb.append("<div class=\"afield-logo-program\" style=\"display:flex;gap:28px;align-items:flex-start;font:13px/1.5 var(--field-font,'Iosevka Web',Iosevka,monospace);color:#c9ccd1;white-space:pre\">")
    sb.append("<div>")
    sb.append(sourceHtml(running.firstOrNull(), program, programLine))
    sb.append("</div><div style=\"min-width:230px\">")
    if (running.isEmpty()) sb.append(heading("finished"))
    running.take(MOST_PROGRAMS).forEach { p ->
        sb.append(heading(if (running.size == 1) "calls" else "calls · turtle ${p.turtles.joinToString(" ") { it.number.toString() }}"))
        sb.append(callsHtml(p))
    }
    if (running.size > MOST_PROGRAMS) sb.append(dim("and ${running.size - MOST_PROGRAMS} more programs"))
    val globals = logo.globals.entries.toList()
    if (globals.isNotEmpty()) {
        sb.append(heading("variables"))
        globals.take(20).forEach { (n, v) -> sb.append("<div>").append(variable(n, v)).append("</div>") }
        if (globals.size > 20) sb.append(dim("and ${globals.size - 20} more"))
    }
    return sb.append("</div></div>").toString()
}

private fun heading(t: String) = "<div style=\"color:#7f8791;margin:6px 0 1px\">${escapeHtmlText(t)}</div>"
private fun dim(t: String) = "<div style=\"color:#7f8791\">${escapeHtmlText(t)}</div>"

private fun variable(name: String, value: Any): String {
    val v = if (value === UNBOUND) "no value yet" else short(value)
    return "<span style=\"color:#8fc7ff\">:${escapeHtmlText(name)}</span> <span style=\"color:#ffd479\">${escapeHtmlText(v)}</span>"
}

private fun short(v: Any): String {
    val s = if (v is Double && !isWhole(v)) "%.2f".format(v) else logoShow(v)
    return if (s.length > 36) s.take(35) + "…" else s
}

private fun callsHtml(p: LogoProcess): String {
    val calls = p.stack.filterIsInstance<ProcFrame>()
    if (calls.isEmpty()) return dim("no procedure")
    val sb = StringBuilder()
    fun row(k: Int) {
        val c = calls[k]
        val now = k == calls.lastIndex
        sb.append("<div style=\"padding-left:${minOf(k, MOST_CALLS) * 7}px${if (now) ";color:#fff" else ""}\">")
        sb.append(if (now) "<b>${escapeHtmlText(c.proc.name)}</b>" else escapeHtmlText(c.proc.name))
        // Its own names first, in the order it lists them.
        val names = c.proc.inputs + (c.vars.keys - c.proc.inputs.toSet()).sorted()
        names.forEach { n -> c.vars[n]?.let { sb.append("  ").append(variable(n, it)) } }
        if (c.again > 0) sb.append("<span style=\"color:#7f8791\">  round ${"%,d".format(c.again + 1)}</span>")
        sb.append("</div>")
    }
    if (calls.size <= MOST_CALLS) calls.indices.forEach(::row) else {
        (0 until 4).forEach(::row)
        sb.append(dim("  … ${"%,d".format(calls.size - MOST_CALLS)} more calls …"))
        (calls.size - (MOST_CALLS - 4) until calls.size).forEach(::row)
    }
    return sb.toString()
}

private fun sourceHtml(p: LogoProcess?, program: String, programLine: Int): String {
    val at = p?.place
    // The innermost procedure whose own lines hold the word; a list it was handed belongs to a caller.
    val proc = p?.stack?.filterIsInstance<ProcFrame>()?.map { it.proc }?.lastOrNull { q ->
        val s = q.source
        s != null && at != null && at.line >= q.firstLine && at.line < q.firstLine + s.count { it == '\n' } + 1
    }
    val first = proc?.firstLine ?: programLine
    val lines = (proc?.source ?: program).trimEnd().split("\n")
    val from = if (lines.size <= MOST_LINES || at == null) 0 else (at.line - first - MOST_LINES / 2).coerceIn(0, lines.size - MOST_LINES)
    return lines.drop(from).take(MOST_LINES).withIndex().joinToString("\n") { (k, l) ->
        if (at == null || first + from + k != at.line || at.col >= l.length) escapeHtmlText(l) else {
            val end = minOf(l.length, at.col + at.len)
            escapeHtmlText(l.substring(0, at.col)) + "<span style=\"background:#ffd479;color:#111;border-radius:2px\">" +
                escapeHtmlText(l.substring(at.col, end)) + "</span>" + escapeHtmlText(l.substring(end))
        }
    }
}
