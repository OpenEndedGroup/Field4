@file:afield.runtime.completion.CompletionCategory("Synthesis")
package afield.audio.synth

import afield.geometry.path.FLine
import afield.graphics.render.LineCaption
import afield.graphics.render.caption
import afield.graphics.render.color
import afield.graphics.render.filled
import afield.graphics.render.stroked
import afield.graphics.render.thickness
import afield.math.linalg.Vector4f
import afield.math.linalg.vec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * This period of the string as a drawing [w] by [h], [phase] 0..1 of the way through it, for `lines(…)`.
 *
 * Above, the string from the bridge (left) to the finger or nut, its sideways motion magnified to
 * fill the space, over the faint shapes it passes through; the bow is the block standing on it,
 * orange while the string is stuck to the hair and white while it slips. Below, the velocity of the
 * string under the bow through the period, with a dot at [phase].
 *
 * ```kotlin
 * var phase = 0.0
 * loop {
 *     phase += 0.01
 *     fiddle.picture?.let { lines(it.drawing(phase), w = 640.0, h = 300.0) }
 * } + audio(fiddle, gain = 1f)
 * ```
 */
fun BowedPicture.drawing(phase: Double, w: Double = 640.0, h: Double = 300.0): List<FLine> {
    val left = 16.0; val right = w - 16.0; val middle = h * 0.34; val reach = h * 0.26
    val top = h * 0.72; val bottom = h - 10.0
    fun x(u: Double) = left + (right - left) * u
    val shapes = List(GHOSTS) { shape(it.toDouble() / GHOSTS, 81) }
    val most = max(1e-9f, shapes.maxOf { s -> s.maxOf { abs(it) } })
    fun string(y: FloatArray, tint: Vector4f, wide: Double) = FLine().apply {
        for (i in y.indices) { val px = x(i / (y.size - 1.0)); val py = middle - reach * y[i] / most; if (i == 0) moveTo(px, py) else lineTo(px, py) }
        thickness = wide; color = tint; stroked = true; filled = false
    }

    val u = phase - floor(phase)
    val now = shape(u, 161)
    val moment = min((u * velocity.size).toInt(), velocity.size - 1)
    val stuck = slip[moment] == 0f
    val hair = if (stuck) vec(1.0, 0.62, 0.29, 1.0) else vec(1.0, 1.0, 1.0, 1.0)

    // The frame keeps the drawing's bounds, and so its scale, the same whatever the string does.
    val frame = FLine().apply { moveTo(0.0, 0.0); lineTo(w, 0.0); lineTo(w, h); lineTo(0.0, h); lineTo(0.0, 0.0); color = vec(0.0, 0.0, 0.0, 0.0); thickness = 1.0 }
    val bowX = x(position); val at = position * (now.size - 1); val i = min(at.toInt(), now.size - 2)
    val bowY = middle - reach * (now[i] + (at - i) * (now[i + 1] - now[i])) / most
    val bow = FLine().apply {
        moveTo(bowX - 5, bowY - 2); lineTo(bowX + 5, bowY - 2); lineTo(bowX + 5, bowY - 26); lineTo(bowX - 5, bowY - 26); lineTo(bowX - 5, bowY - 2)
        filled = true; stroked = false; color = hair
    }
    val ends = FLine().apply { for (e in listOf(left, right)) { moveTo(e, middle - 14); lineTo(e, middle + 14) }; thickness = 3.0; color = vec(1.0, 1.0, 1.0, 0.7) }
    ends.caption = LineCaption("bridge", left - 6, middle + 20, 12.0, vec(1.0, 1.0, 1.0, 0.6))

    val low = velocity.min(); val high = max(velocity.max(), low + 1e-6f)
    fun vy(v: Float) = bottom - (bottom - top) * (v - low) / (high - low)
    val trace = FLine().apply {
        val step = max(1, velocity.size / 400)
        for (k in velocity.indices step step) { val px = x(k / (velocity.size - 1.0)); val py = vy(velocity[k]).toDouble(); if (k == 0) moveTo(px, py) else lineTo(px, py) }
        thickness = 1.5; color = vec(0.48, 0.85, 1.0, 1.0)
    }
    trace.caption = LineCaption(if (stuck) "the bow has the string" else "the string slips back", right, top - 22, 13.0, hair, anchor = "end")
    val zero = FLine().apply { moveTo(left, vy(0f).toDouble()); lineTo(right, vy(0f).toDouble()); thickness = 1.0; color = vec(1.0, 1.0, 1.0, 0.25) }
    zero.caption = LineCaption("velocity under the bow", left, top - 22, 13.0, vec(0.48, 0.85, 1.0, 0.9))
    val dot = FLine().apply { val cx = x(u); val cy = vy(velocity[moment]).toDouble(); for (k in 0..24) { val a = 2 * PI * k / 24; if (k == 0) moveTo(cx + 5, cy) else lineTo(cx + 5 * cos(a), cy + 5 * sin(a)) }; filled = true; stroked = false; color = hair }

    return listOf(frame) + shapes.map { string(it, vec(0.48, 0.85, 1.0, 0.13), 1.0) } + ends + string(now, vec(0.48, 0.85, 1.0, 1.0), 3.0) + bow + zero + trace + dot
}

private const val GHOSTS = 16
