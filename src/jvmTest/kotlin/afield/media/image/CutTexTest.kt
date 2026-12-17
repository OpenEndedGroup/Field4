package afield.media.image

import kotlin.math.abs
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertTrue

/** Cut anisotropic kernel images (`imaging_cuttex.kt`). */
class CutTexTest {

    /** The analytic gradient matches central finite differences, with and without cuts. */
    @Test
    fun gradientMatchesFiniteDifferences() {
        val card = cutTexTestCard(24, 24)
        for (cuts in listOf(true, false)) {
            val fit = card.fitCutTex(CutTexOptions(kernels = 16, iterations = 5, cuts = cuts, seed = 3))
            val p = fit.params.copyOf()
            // move the cuts into the footprints so their gradient is not vanishingly small
            if (cuts) for (k in 0 until fit.kernelCount) p[k * CUTTEX_STRIDE + 10] = 0.3
            val ref = DoubleArray(24 * 24 * 3) { card.data[it].toDouble() }
            val g = DoubleArray(p.size)
            cutTexLossAndGradient(p, ref, 24, 24, 0.8, cuts, g)
            var worst = 0.0
            for (i in p.indices) {
                if (!cuts && i % CUTTEX_STRIDE >= 9) continue
                val e = 1e-5
                val a = p.copyOf().also { it[i] += e }; val b = p.copyOf().also { it[i] -= e }
                val fd = (cutTexLossAndGradient(a, ref, 24, 24, 0.8, cuts, DoubleArray(p.size)) -
                    cutTexLossAndGradient(b, ref, 24, 24, 0.8, cuts, DoubleArray(p.size))) / (2 * e)
                worst = max(worst, abs(fd - g[i]) / (abs(fd) + abs(g[i]) + 1e-7))
            }
            println("cuttex gradient check cuts=$cuts worst relative error ${"%.2e".format(worst)}")
            assertTrue(worst < 1e-3, "gradient mismatch $worst (cuts=$cuts)")
        }
    }

    /** At equal kernel count, cuts give a higher PSNR and sharper edges on hard-edged content. */
    @Test
    fun cutsBeatPlainKernelsAtEqualCount() {
        val card = cutTexTestCard(64, 64)
        val opts = CutTexOptions(kernels = 128, iterations = 600)
        val plain = card.fitCutTex(opts.copy(cuts = false))
        val cut = card.fitCutTex(opts)
        val pr = plain.render(); val cr = cut.render()
        val pP = pr.psnr(card); val pC = cr.psnr(card)
        val sP = pr.edgePsnr(card); val sC = cr.edgePsnr(card)
        println("cuttex N=128 64x64: no-cut PSNR ${"%.2f".format(pP)} dB edge PSNR ${"%.2f".format(sP)} dB; " +
            "cut PSNR ${"%.2f".format(pC)} dB edge PSNR ${"%.2f".format(sC)} dB; active cuts ${cut.activeCuts}")
        // ablations, printed for dev_docs/CUTTEX.md: learned heights, and a no-cut fit run 3x as long
        val tall = card.fitCutTex(opts.copy(heights = true)).render()
        println("cuttex N=128 64x64: cuts + heights PSNR ${"%.2f".format(tall.psnr(card))} dB edge PSNR ${"%.2f".format(tall.edgePsnr(card))} dB")
        val long = card.fitCutTex(opts.copy(cuts = false, iterations = 1800)).render()
        println("cuttex N=128 64x64: no-cut x3 steps PSNR ${"%.2f".format(long.psnr(card))} dB edge PSNR ${"%.2f".format(long.edgePsnr(card))} dB")
        assertTrue(plain.losses.last() < plain.losses.first(), "no-cut fit did not descend")
        assertTrue(cut.losses.last() < cut.losses.first(), "cut fit did not descend")
        assertTrue(pC > pP + 1.0, "cuts should gain at least 1 dB: $pC vs $pP")
        assertTrue(sC > sP + 1.0, "cuts should gain at least 1 dB on the edges: $sC vs $sP")
    }
}
