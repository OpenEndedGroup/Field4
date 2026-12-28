// Sliders own the raw Params. Smoothed copies change phase
// velocity only; they never reset an accumulator.
val rootControl = Param(110f)
val spreadControl = Param(1.04f)
val morphControl = Param(0f)
val rollOffControl = Param(0.08f)
slider(
    "root (Hz)",
    min = 55.0,
    max = 220.0,
    initialValue = 110.0,
) {
    rootControl.base = it.toFloat()
}
slider(
    "geometric ratio",
    min = 1.005,
    max = 1.06,
    initialValue = 1.04,
) {
    spreadControl.base = it.toFloat()
}
slider(
    "geometric to arithmetic",
    min = 0.0,
    max = 1.0,
    initialValue = 0.0,
) {
    morphControl.base = it.toFloat()
}
slider(
    "gain roll-off",
    min = 0.0,
    max = 0.25,
    initialValue = 0.08,
) {
    rollOffControl.base = it.toFloat()
}
val loom = SineLoom(
    rootControl.smoothed(0.04f),
    spreadControl.smoothed(0.04f),
    morphControl.smoothed(0.04f),
    rollOffControl.smoothed(0.04f),
)

val left = 68.0
val right = 695.0
val top = 58.0
val bottom = 370.0
fun snapshotLines(s: SineLoomSnapshot): List<FLine> {
    val out = mutableListOf<FLine>()
    val maxHz = maxOf(850.0, s.frequencies.max() * 1.08)
    fun x(p: Int): Double {
        return left + (p + 50) * (right - left) / 100
    }
    fun y(hz: Double): Double {
        val clamped = hz.coerceIn(0.0, maxHz)
        return bottom - clamped * (bottom - top) / maxHz
    }
    val grid = vec(0.40, 0.45, 0.55, 0.30)
    for (fraction in listOf(0.0, 0.5, 1.0)) {
        val yy = bottom - fraction * (bottom - top)
        out +=
            FLine().moveTo(left, yy).lineTo(right, yy).also {
                it.color = grid
                it.thickness = 1.0
            }
    }
    val largest = s.gains.maxOf { abs(it) }.coerceAtLeast(1e-9)
    val spine = FLine().moveTo(x(-50), y(s.frequencies[0]))
    for (voice in 0 until SineLoomLaw.VOICE_COUNT) {
        val p = voice - 50
        val hz = s.frequencies[voice]
        val relative = abs(s.gains[voice]) / largest
        val strength = sqrt(relative).coerceIn(0.0, 1.0)
        val color = vec(
            0.25 + 0.65 * s.morph,
            0.72 - 0.20 * s.morph,
            1.0 - 0.65 * s.morph,
            if (hz > 0.0) 0.12 + 0.88 * strength else 0.08,
        )
        out +=
            FLine().moveTo(x(p), bottom).lineTo(x(p), y(hz)).also {
                it.color = color
                it.thickness = 0.7 + 2.0 * strength
                it.pointed = true
                it.pointSize = 0.6 + strength
            }
        if (voice > 0) spine.lineTo(x(p), y(hz))
    }
    spine.color = vec(0.85, 0.88, 1.0, 0.55)
    spine.thickness = 1.2
    out += spine
    fun label(
        text: String,
        x: Double,
        y: Double,
        anchor: String,
    ): FLine {
        return FLine().moveTo(x, y).also {
            val ink = vec(0.72, 0.76, 0.84, 1.0)
            it.color = ink
            it.caption = LineCaption(
                text,
                x,
                y,
                14.0,
                ink,
                anchor = anchor,
            )
        }
    }
    out += label("0", left - 10, bottom - 5, "end")
    out +=
        label(
            "${(maxHz / 2).roundToInt()} Hz",
            left - 10,
            (top + bottom) / 2,
            "end",
        )
    out +=
        label(
            "${maxHz.roundToInt()} Hz",
            left - 10,
            top - 5,
            "end",
        )
    out +=
        label(
            "signed partial -50 ... 0 ... +50",
            (left + right) / 2,
            bottom + 24,
            "middle",
        )
    return out
}
loop {
    val published = loom.snapshot
    if (published != null) {
        val cycleNote = "Render cycle ${published.cycle}: "
        val sourceNote = "one audio-published snapshot."
        showPlane(
            snapshotLines(published),
            title = "SineLoom: ${published.audibleVoices} voices",
            caption = cycleNote + sourceNote,
            width = 720,
            height = 430,
            padding = 0.0,
            window = Rect(0.0, 0.0, 720.0, 430.0),
        )
    }
} + audio(loom * 0.4f, gain = 0.4f)
