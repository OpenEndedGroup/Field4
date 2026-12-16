val W = 256
val H = 256

// The engine's own Gray-Scott: two storage buffers it steps between, and a draw into the window.
// Re-running this box makes a new engine and releases the last one's buffers.
val rd = ReactionDiffusionGpu(RD_GRAY_SCOTT, width = W, height = H, name = "rd-buffer-paint")
rd.preset("worms")
rd.substeps = 8
rd.upload(FloatArray(W * H * 4) { if (it % 4 == 0) 1f else 0f }) // u = 1, v = 0 everywhere
rd.installInto()
prop<ReactionDiffusionGpu>(bpEngine) = rd

/*
Editing the live state. rd.edit { } queues an edit; the engine pauses stepping until every
frame that might still use its buffers has finished, maps the buffer the shader reads, runs
the edit on a BufferCanvas over that memory (four floats a cell: u, v, unused, unused),
copies it into the other half, and steps on from the edited cells.
*/
fun edit(op: BufferCanvas.() -> Unit) = rd.edit(op)
edit { paint(128.0, 128.0, radius = 6.0, value = floatArrayOf(0.5f, 0.25f), hardness = 1.0) }

/*
The drawing layer. A frame on the canvas stands for the buffer, two world units per cell,
and a space maps it to cell coordinates. Gestures become edits.
*/
val pad = 2.0 * W
notation {
    frame("gpu buffer", frame.x + frame.w + 460, frame.y, pad, 2.0 * H)
}
val cells = notation.space("gpu buffer", x = 0.0..W.toDouble(), y = 0.0..H.toDouble())
fun cellRect(m: Mark): CellRect {
    val a = cells.toSpace(vec(m.bounds.x, m.bounds.y))
    val b = cells.toSpace(vec(m.bounds.x + m.bounds.w, m.bounds.y + m.bounds.h))
    return CellRect(a.x.toInt(), a.y.toInt(), maxOf(1, (b.x - a.x).toInt()), maxOf(1, (b.y - a.y).toInt()))
}
val log = mutableListOf<String>()
fun note(s: String) {
    log += s
    markdown("gestures", log.takeLast(8).joinToString("\n\n"))
}

// A freehand stroke paints: v = 0.25 under the brush, which the reaction grows.
notation.onStroke { s ->
    val path = s.points.map { cells.toSpace(it).let { p -> p.x.toDouble() to p.y.toDouble() } }
    edit { stroke(path, radius = 3.0, value = floatArrayOf(0.5f, 0.25f), opacity = 0.8) }
    note("stroke: painted ${path.size} points")
}
// A rectangle blurs what is under it, an ellipse erases it back to u = 1, v = 0.
val handled = mutableSetOf<String>()
notation.onChange { e ->
    for (m in e.added + e.updated) {
        if (m.id in handled || m.box != null) continue
        val r = cellRect(m)
        if (r.w < 3 || r.h < 3) continue
        when (m.kind) {
            MarkType.RECTANGLE -> {
                handled += m.id
                edit { blur(r, sigma = 3.0) }
                note("rectangle: blurred $r")
            }
            MarkType.ELLIPSE -> {
                handled += m.id
                edit { fill(r, floatArrayOf(1f, 0f, 0f, 0f)) }
                note("ellipse: erased $r")
            }
            else -> {}
        }
    }
}
// An arrow from inside a rectangle copies that rectangle to the arrow's end.
notation.onArrow { a ->
    val start = a.start ?: return@onArrow
    val end = a.end ?: return@onArrow
    val source = notation.marks.firstOrNull {
        it.kind == MarkType.RECTANGLE &&
            start.x in it.bounds.x..(it.bounds.x + it.bounds.w) &&
            start.y in it.bounds.y..(it.bounds.y + it.bounds.h)
    } ?: return@onArrow
    val r = cellRect(source)
    val to = cells.toSpace(end)
    edit { clone(r, to.x.toInt() - r.w / 2, to.y.toInt() - r.h / 2) }
    note("arrow: copied $r to (${to.x.toInt()}, ${to.y.toInt()})")
}

// Edits from code go through the same queue: two seeds that will meet.
edit { paint(60.0, 60.0, radius = 5.0, value = floatArrayOf(0.5f, 0.25f), hardness = 1.0) }
edit { paint(200.0, 190.0, radius = 5.0, value = floatArrayOf(0.5f, 0.25f), hardness = 1.0) }

// A readback of the same buffer every two seconds, v drawn unscaled over 0..0.5.
frames {
    while (true) {
        val s = snapshot(rd)
        val view = bufferCanvas(s.field("v").data, width = W)
        view.map = ValueMap.Linear(0.0, 0.5)
        val row60 = (48..72 step 4).joinToString(" ") { x -> view[x, 60].f3 }
        display("state", view.toHTML() + "<pre>${s.steps} steps\nv along row 60, x = 48..72 step 4: $row60</pre>")
        repeat(120) { frame() }
    }
}
