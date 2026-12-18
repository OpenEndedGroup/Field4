package afield.graphics.render

import afield.audio.engine.WavFloatArrayLoader
import afield.math.linalg.Vector3f
import java.io.File
import java.util.Random
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * [TopoSplats.takens], the bridge `chain_sound_shapes.md` uses to turn a sound into a trajectory, and
 * [TopoSplats.loudest], which picks the stretch of the clip to embed. A sine at a quarter-period lag
 * is a circle: flat (no third principal component) and of constant radius. Noise fills all three.
 * The last test runs the page's whole route on a tracked clip, through to pixels.
 */
class TopoSplatsTakensTest {

    private fun sine(n: Int, period: Double) = FloatArray(n) { sin(2 * PI * it / period).toFloat() }

    private fun spread(high: Array<DoubleArray>): DoubleArray {
        val cov = Array(3) { DoubleArray(3) }
        val p = TopoSplats.pca(high)
        for (r in p) for (a in 0 until 3) for (b in 0 until 3) cov[a][b] += r[a] * r[b] / p.size
        return TopoSplats.symmetricEigen(cov).first
    }

    @Test
    fun `rows are delayed copies of the signal`() {
        val s = FloatArray(100) { it.toFloat() }
        val e = TopoSplats.takens(s, lag = 3, dims = 4, count = 10, start = 5, stride = 2)
        assertEquals(10, e.size)
        assertEquals(4, e.dims)
        assertEquals(listOf(9.0, 12.0, 15.0, 18.0), e.high[2].toList())
        assertEquals(0.0, e.t.first())
        assertEquals(1.0, e.t.last())
        assertFailsWith<IllegalArgumentException> { TopoSplats.takens(s, lag = 30, dims = 4, count = 10) }
    }

    @Test
    fun `a sine at a quarter period lag embeds as a flat circle`() {
        val period = 40.0
        val e = TopoSplats.takens(sine(4000, period), lag = 10, dims = 3, count = 400)
        val values = spread(e.high)
        assertTrue(values[2] < 1e-6 * values[0], "third component ${values[2]} vs ${values[0]}")
        val radii = e.high.map { sqrt(it[0] * it[0] + it[1] * it[1]) }
        assertTrue(radii.max() - radii.min() < 1e-3, "radius varies ${radii.min()}..${radii.max()}")
    }

    @Test
    fun `noise fills all three principal directions`() {
        val r = Random(3)
        val noise = FloatArray(5000) { r.nextGaussian().toFloat() }
        val values = spread(TopoSplats.takens(noise, lag = 1, count = 2000).high)
        assertTrue(values[2] > 0.5 * values[0], "noise collapsed: ${values.toList()}")
    }

    @Test
    fun `loudest finds the burst`() {
        val s = FloatArray(10_000)
        for (i in 6000 until 6500) s[i] = sin(i * 0.3).toFloat()
        val at = TopoSplats.loudest(s, 500)
        assertTrue(at in 5990..6010, "found $at")
    }

    @Test
    fun `a tracked clip goes through the page's route to a picture`() {
        val file = File("public/docs/assets/waveform_morph/flute-source.wav")
        if (!file.exists() || file.length() < 1000) return // LFS pointer in a sparse checkout
        val wav = WavFloatArrayLoader.loadWavToFloatArray(file.absolutePath)
        val start = TopoSplats.loudest(wav.samples, 4000)
        val sound = TopoSplats.takens(wav.samples, lag = 4, count = 1500, start = start)
        val layout = TopoSplats.normalized(TopoSplats.pca(sound.high))
        val fit = TopoSplats.fit(sound.high, layout, TopoSplats.knn(sound.high, 6, window = 4), surface = 0.0, scale = 0.7)
        val pixels = TopoSplats.render(TopoSplats.pack(fit, sound.t), sound.size, Vector3f(0f, 0f, 3.4f), 200, 160)
        val lit = pixels.count { it != 0xff101014.toInt() }
        assertTrue(lit > pixels.size / 50, "only $lit of ${pixels.size} pixels drawn")
    }
}
