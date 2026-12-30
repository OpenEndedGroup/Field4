package afield.audio.synth

import afield.audio.modal.drumMesh
import afield.audio.modal.fitPolygonToUnit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * The clips on `public/docs/bowed_strings.md`, rendered offline for the docs runner's `audio="…"`
 * fences, through the same [BowedStrings] a box plays.
 */
object BowedDocs {
    private fun phrase(b: BowedStrings) =
        bowedRender(9.0, b) { play(pat("<[g3 b3 d4 g4] [a4 fs4 d4 a3] [b3 d4 g4 b4] g4>"), cycles = 4, cps = 0.5, velocity = 0.6, startFrame = 0) }

    /** An outline like a violin's, as alternating x and y: two bouts and a waist. */
    val violinOutline: DoubleArray
        get() = fitPolygonToUnit(DoubleArray(400) { i ->
            val t = 2 * PI * (i / 2) / 200
            val y = -cos(t)
            val width = 0.52 * exp(-((y + 0.55) / 0.5).let { it * it }) + 0.42 * exp(-((y - 0.6) / 0.42).let { it * it })
            if (i % 2 == 0) (if (sin(t) >= 0) 1.0 else -1.0) * width * kotlin.math.abs(sin(t)).let { s -> Math.pow(s, 0.35) } else y
        })

    /** Every scene by name. */
    val scenes: Map<String, () -> StereoRender> = mapOf(
        "phrase" to { phrase(BowedStrings()) },
        "phrase-vibrato" to { phrase(BowedStrings(pitch = Param(0f).modulate(SineOsc(freq = Param(5.5f)) * 0.18f))) },
        "phrase-thermal" to { phrase(BowedStrings(rosin = Rosin.Thermal)) },
        "phrase-drawn" to { phrase(BowedStrings(body = BowedBody.drawn(drumMesh(violinOutline, 0.05).modes(60), 0.28, 0.45))) },
        "force" to { bowedRender(9.0, BowedStrings(speed = Param(0.2f), force = Param(0.03f).also { p -> p.supplier = { (0.03 * Math.pow(100.0, (time / 8.0).coerceIn(0.0, 1.0))).toFloat() } }, pitch = Param(55f))) },
        "sympathy" to { bowedRender(5.0, BowedStrings(room = Param(0f))) { noteOn(62, 0.7, 0, onString = 0); noteOff(62, 96_000) } },
        "harmonics" to {
            // The open G, then the octave and the twelfth, each a light finger at a node.
            fun third(vararg v: Float) = Param(v[0]).also { p -> p.supplier = { v[(time / 3).toInt().coerceIn(0, 2)] } }
            bowedRender(9.0, BowedStrings(speed = Param(0.3f), force = Param(0.35f), position = third(0.13f, 0.09f, 0.06f), pitch = Param(55f), touch = third(0f, 0.5f, 0.3f), touchAt = third(0.5f, 0.5f, 1f / 3)))
        },
    )

    /** Offline-renders scene [name] to a stereo 16-bit WAV at [outPath], peak-normalised to 0.89. */
    fun renderWav(name: String, outPath: String) {
        val r = scenes[name]?.invoke() ?: error("no bowed scene '$name'; have ${scenes.keys}")
        require(r.left.all { it.isFinite() } && r.peak > 0f) { "scene '$name' rendered silence or non-finite samples" }
        r.writeWav(java.io.File(outPath), 0.89f)
    }
}
