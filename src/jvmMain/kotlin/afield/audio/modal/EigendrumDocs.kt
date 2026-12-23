/**
 * Offline audio figures for `public/docs/eigendrum.md`: each scene meshes a drum, solves its
 * modes and renders one strike to a WAV, through the `renderWav(name, path)` contract the docs
 * runner's `audio="…"` fences call.
 */
package afield.audio.modal

import afield.audio.engine.WavFloatArrayWriter
import kotlin.math.PI
import kotlin.math.sin

/** The eigendrum page's audio scenes. */
object EigendrumDocs {
    private val square = doubleArrayOf(0.0, 0.0, 1.0, 0.0, 1.0, 1.0, 0.0, 1.0)
    private const val SR = 44100

    /** Scene names [renderWav] accepts. */
    val scenes = listOf("square-centre", "square-off", "kac-a", "kac-b", "polar", "disk-bare", "disk-raman", "disk-syahi", "triad", "crossing-rank", "crossing-mode", "near-miss-slow", "near-miss-fast", "morph-play")

    /** The heart-ish outline the page's "Your own drum" box falls back to, as x, y coordinates. */
    val heart: DoubleArray
        get() = polarPolygon(200) { t -> 1 + 0.35 * kotlin.math.sin(t) * kotlin.math.abs(kotlin.math.cos(t)) + 0.15 * kotlin.math.cos(3 * t) }

    // a tabla is struck between the edge of the syahi and the rim
    private fun strikeDisk(modes: DrumModes) = modes.render(modes.strike(0.62, 0.15, 0.04), 220.0, 2.5)

    /** Render scene [name] (one of [scenes]) to a mono 16-bit WAV at [outPath]. */
    fun renderWav(name: String, outPath: String) {
        val audio = render(name)
        require(audio.any { it != 0f }) { "scene '$name' rendered silence" }
        WavFloatArrayWriter.writeMono16(outPath, audio, SR, normalizePeak = 0.9f)
    }

    /** The samples of scene [name]. */
    fun render(name: String): FloatArray = when (name) {
        "square-centre" -> drumMesh(square, 0.05).modes(16).let { it.render(it.strike(0.5, 0.5), 120.0) }
        "square-off" -> drumMesh(square, 0.05).modes(16).let { it.render(it.strike(0.31, 0.22), 120.0) }
        "kac-a" -> drumMesh(KacPair.drumA, 0.06).modes(16).let { it.render(it.strike(1.5, 1.5, 0.05), 140.0, 2.0) }
        "kac-b" -> drumMesh(KacPair.drumB, 0.06).modes(16).let { it.render(it.strike(1.5, 1.5, 0.05), 140.0, 2.0) }
        "polar" -> polarDrumMesh(0.06) { t -> 1 + 0.3 * kotlin.math.cos(5 * t) }.modes(16).let { it.render(it.strike(0.35, 0.1), 100.0) }
        "disk-bare" -> strikeDisk(polarDrumMesh(0.06) { 1.0 }.modes(15))
        "disk-raman" -> strikeDisk(loadedDisk(Raman.compositeRadius, Raman.compositeMassRatio, h = 0.06).modes(15))
        "disk-syahi" -> strikeDisk(designSyahi(2, h = 0.08).modes)
        "triad" -> designShape(doubleArrayOf(4.0, 5.0, 6.0), start = PolarShape.fromPolygon(heart, 3), h = 0.08).shape
            .let { polarDrumMesh(0.06) { 1.0 }.polarMorphed(it).modes(12) }
            .let { it.render(it.strike(0.3, 0.25, 0.04), 220.0, 2.5) }
        "crossing-rank" -> ringThrough(ovals.path(-0.3, 0.0, 0.12, steps = 65).map { ByRank(ovals.at(it.u, it.v)) })
        "crossing-mode" -> ringThrough(ovals.path(-0.3, 0.0, 0.12, steps = 65))
        "near-miss-slow" -> nearMiss(2.0)
        "near-miss-fast" -> nearMiss(0.02)
        "morph-play" -> play()
        else -> throw IllegalArgumentException("unknown eigendrum scene '$name'; known: $scenes")
    }

    /** The page's two-parameter family: u squeezes the drum to an oval, v gives it three corners. */
    val ovals: DrumFamily by lazy {
        DrumFamily(-0.3..0.3, -0.3..0.3, uSamples = 13, vSamples = 13) { u, v -> PolarShape.of(u, v) }
    }

    /** A drum of a family without its family: a plain set of modes, which [ModalDrum] can only match by pitch order. */
    private class ByRank(private val pose: DrumPose) : ModeSet by pose

    // The sixth mode alone, ringing while the drum morphs once through the list.
    private fun ringThrough(shapes: List<ModeSet>): FloatArray {
        val drum = ModalDrum(shapes[0], fundamental = 220.0, alpha = 0.4, beta = 0.02, morph = shapes, morphPeriod = 3.0)
        drum.ring(5)
        return drum.record(3.0, SR)
    }

    // The sixth mode alone, held, taken past a mode of its own symmetry in [sweep] seconds, and held.
    private fun nearMiss(sweep: Double): FloatArray {
        var pose = ovals.at(0.15, 0.2)
        val drum = ModalDrum(pose, fundamental = 220.0, alpha = 0.4, beta = 0.02, pickupX = -0.65, pickupY = 0.0)
        drum.ring(5)
        return drum.record(3.5, SR) { t ->
            val u = 0.15 + 0.13 * ((t - 0.5) / sweep).coerceIn(0.0, 1.0)
            if (u != pose.u) { pose = ovals.follow(pose, u, 0.2); drum.retune(pose) }
        }
    }

    // Eight strikes while the shape wanders round the plane.
    private fun play(): FloatArray {
        var pose = ovals.at(0.0, 0.0)
        val drum = ModalDrum(pose, fundamental = 110.0, alpha = 0.9, beta = 0.12)
        var next = 0
        return drum.record(8.0, SR) { t ->
            val a = 2 * PI * t / 5
            pose = ovals.follow(pose, 0.27 * sin(a), 0.27 * sin(1.5 * a))
            drum.retune(pose)
            if (t >= next * 0.9 && next < 8) { drum.strike(0.35, 0.2 - 0.05 * (next % 3), 0.05); next++ }
        }
    }
}
