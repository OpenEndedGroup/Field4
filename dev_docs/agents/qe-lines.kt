// Launch this box. Change the sentence or the number of steps revealed per frame.
val sentence = "∃ x: x^2 = a ∧ x > 1"
val stepsPerFrame = 1
val width = 760.0
val height = 300.0
var latestTrace: afield.math.qe.QETrace? = null

frames {
    val job = afield.math.qe.QE.start(sentence)
    try {
        var shown = 0
        while (frame()) {
            val trace = job.snapshot()
            latestTrace = trace
            val count = trace.steps.size
            if (count > shown) {
                shown = minOf(count, shown + stepsPerFrame.coerceAtLeast(1))
                val current = trace[shown]
                val drawing = FLine()
                val dx = (width - 24.0) / maxOf(1, count - 1)
                val base = height - 70.0

                for (step in trace.steps.take(shown)) {
                    val x = 12.0 + dx * (step.id - 1)
                    val length = 4.0 + 3.0 * ln(1.0 + step.text.length)
                    drawing.moveTo(x, base).lineTo(x, base + length)
                    for (parent in step.parents) {
                        val from = 12.0 + dx * (parent - 1)
                        val rise = 10.0 + 0.34 * (x - from)
                        drawing.moveTo(from, base).cubicTo(from, base - rise, x, base - rise, x, base)
                    }
                }
                for (step in trace.ancestry(shown)) {
                    val x = 12.0 + dx * (step.id - 1)
                    drawing.moveTo(x, base + 44.0).lineTo(x, base + 56.0)
                }
                lines(
                    drawing,
                    channel = "proof",
                    w = width,
                    h = height,
                    framing = LinesFraming.fixed(0.0, 0.0, width, height),
                )
                println("#$shown ${current.rule}   ${current.text}   ← ${trace.origins(shown)}")
            }
            if (trace.state != afield.math.qe.QEState.RUNNING && shown == count) {
                println(trace.result ?: trace.error)
                break
            }
        }
    } finally {
        job.close()
    }
}
