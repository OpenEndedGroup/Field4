import afield.geometry.path.*
import afield.graphics.render.*
import afield.math.linalg.*

// Place several drawings on one sheet. Use the same frame for every layer.
object Paper {
    fun fit(points: List<Vec3>, x: Double, y: Double, w: Double, h: Double): (Vec3) -> Vec3 {
        val left = points.minOf { it.x }
        val right = points.maxOf { it.x }
        val top = points.minOf { it.y }
        val bottom = points.maxOf { it.y }
        val scale = minOf(w / maxOf(0.001f, right - left), h / maxOf(0.001f, bottom - top))
        return { p ->
            vec(
                x + w / 2 + scale * (p.x - (left + right) / 2),
                y + h / 2 + scale * (p.y - (top + bottom) / 2),
                0,
            )
        }
    }

    fun tab(
        x: Double,
        y: Double,
        w: Double,
        text: String,
        active: Boolean = false,
        click: (() -> Unit)? = null,
    ) = FLine().apply {
        moveTo(x, y)
        lineTo(x + w, y)
        lineTo(x + w, y + 28)
        lineTo(x, y + 28)
        close()
        filled = true
        stroked = false
        color = if (active) vec(0.95, 0.7, 0.44, 1) else vec(0.11, 0.11, 0.11, 1)
        val ink = if (active) vec(0, 0, 0, 1) else vec(1, 1, 1, 1)
        caption = LineCaption(text, x + w / 2, y + 7, size = 14.0, color = ink, anchor = "middle")
        if (click != null) {
            hoverColor = vec(0.35, 0.46, 0.55, 1)
            onClick = { click() }
        }
    }
}

// Signatures of the three drawing passes. Garden supplies the callbacks.
fun interface Plant {
    operator fun invoke(lobe: CurveLobe, pairs: Int, sweep: Double, spread: Double): List<FLine>
}
fun interface PatchMap {
    operator fun invoke(book: CurveLobes, here: CurveLobe, pick: (CurveLobe) -> Unit): List<FLine>
}
fun interface ProfilePlot {
    operator fun invoke(lobe: CurveLobe, at: Double, scan: (Double) -> Unit): List<FLine>
}
