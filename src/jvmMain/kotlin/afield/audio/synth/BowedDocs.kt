package afield.audio.synth

import afield.audio.modal.drumMesh

/**
 * The clips on `public/docs/bowed_strings.md`, rendered offline for the docs runner's `audio="…"`
 * fences, through the same [BowedStrings] a box plays.
 */
object BowedDocs {
    private fun phrase(b: BowedStrings) =
        bowedRender(9.0, b) { play(pat("<[g3 b3 d4 g4] [a4 fs4 d4 a3] [b3 d4 g4 b4] g4>"), cycles = 4, cps = 0.5, velocity = 0.6, startFrame = 0) }

    /**
     * A freehand shape with a hooked head, an arm and a notched back, drawn on the drawing layer, as
     * alternating x and y. Its larger side is 1; the last point joins the first.
     */
    val drawnOutline: DoubleArray
        get() = doubleArrayOf(
            0.163, 0.240, 0.065, 0.359, 0.000, 0.468, 0.062, 0.480, 0.093, 0.505, 0.106, 0.529,
            0.103, 0.597, 0.050, 0.691, 0.080, 0.721, 0.113, 0.788, 0.132, 0.800, 0.112, 0.853,
            0.148, 0.860, 0.197, 0.891, 0.218, 0.918, 0.234, 0.960, 0.247, 0.978, 0.283, 0.991,
            0.364, 0.999, 0.450, 1.000, 0.488, 0.990, 0.506, 0.974, 0.520, 0.945, 0.559, 0.745,
            0.596, 0.739, 0.836, 0.735, 0.849, 0.734, 0.873, 0.708, 0.900, 0.648, 0.923, 0.559,
            0.928, 0.520, 0.917, 0.506, 0.865, 0.478, 0.818, 0.462, 0.754, 0.457, 0.734, 0.466,
            0.688, 0.529, 0.662, 0.552, 0.602, 0.554, 0.529, 0.514, 0.498, 0.483, 0.482, 0.455,
            0.482, 0.445, 0.536, 0.407, 0.567, 0.374, 0.574, 0.329, 0.571, 0.311, 0.557, 0.293,
            0.539, 0.280, 0.506, 0.268, 0.450, 0.268, 0.378, 0.290, 0.339, 0.315, 0.326, 0.317,
            0.328, 0.282, 0.351, 0.248, 0.382, 0.229, 0.479, 0.197, 0.503, 0.179, 0.512, 0.163,
            0.512, 0.131, 0.499, 0.110, 0.453, 0.060, 0.399, 0.019, 0.366, 0.003, 0.341, 0.000,
            0.329, 0.066, 0.306, 0.093, 0.258, 0.129, 0.242, 0.162, 0.241, 0.193, 0.217, 0.219,
        )

    /** Every scene by name. */
    val scenes: Map<String, () -> StereoRender> = mapOf(
        "phrase" to { phrase(BowedStrings()) },
        "phrase-vibrato" to { phrase(BowedStrings(pitch = Param(0f).modulate(SineOsc(freq = Param(5.5f)) * 0.18f))) },
        "phrase-thermal" to { phrase(BowedStrings(rosin = Rosin.Thermal)) },
        "phrase-drawn" to {
            val mesh = drumMesh(drawnOutline, 1.0 / 32)
            phrase(BowedStrings(body = BowedBody.drawn(mesh.modes(60), mesh.x.average() + 0.035, mesh.y.average())))
        },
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
