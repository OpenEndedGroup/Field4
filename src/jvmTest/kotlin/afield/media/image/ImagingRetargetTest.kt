package afield.media.image

import afield.geometry.path.polylineFrom
import afield.math.linalg.Vec2
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Seam carving and calligraphic cutting (`imaging_retarget.kt`). */
class ImagingRetargetTest {

    /** A light, faintly noisy field with a dark straight line from (x0, 0) to (x1, h-1), 3 px wide. */
    private fun lineImage(w: Int, h: Int, x0: Double, x1: Double, seed: Int = 1): Img {
        val rnd = Random(seed)
        return Img.generate(w, h) { x, y ->
            val cx = x0 + (x1 - x0) * y / (h - 1)
            val d = abs(x - cx)
            val ink = (1.0 - (d - 1.0).coerceIn(0.0, 1.0))
            (0.85 - 0.7 * ink + 0.04 * (rnd.nextDouble() - 0.5)).toFloat()
        }
    }

    /** Per row, the darkness-weighted centroid of the line; then RMS distance from the best-fit straight line. */
    private fun straightnessRms(img: Img): Double {
        val ys = ArrayList<Double>(); val cs = ArrayList<Double>()
        for (y in 0 until img.height) {
            var sw = 0.0; var sx = 0.0
            for (x in 0 until img.width) {
                val dark = (0.6 - img.at(x, y)).coerceAtLeast(0.0)
                sw += dark; sx += dark * (x + 0.5)
            }
            if (sw > 0) { ys += y.toDouble(); cs += sx / sw }
        }
        val n = ys.size
        val my = ys.average(); val mc = cs.average()
        var sxy = 0.0; var syy = 0.0
        for (i in 0 until n) { sxy += (ys[i] - my) * (cs[i] - mc); syy += (ys[i] - my) * (ys[i] - my) }
        val b = sxy / syy
        var r = 0.0
        for (i in 0 until n) { val e = cs[i] - (mc + b * (ys[i] - my)); r += e * e }
        return sqrt(r / n)
    }

    @Test
    fun seamCarvingRemovesExactlyNColumns() {
        val img = Img.generateRGB(64, 40) { x, y -> Triple(x / 63f, y / 39f, 0.5f) }
        val r = img.seamCarve(64 - 17)
        assertEquals(47, r.image.width)
        assertEquals(40, r.image.height)
        assertEquals(3, r.image.channels)
        assertEquals(17, r.seams.size)
    }

    @Test
    fun findsTheEnergyMinimalSeam() {
        // energy 1 everywhere except a zero-cost path that wanders by one column per row
        val w = 20; val h = 12
        val path = IntArray(h) { y -> 5 + (if (y < 6) y else 11 - y) }
        val e = Img.generate(w, h) { x, y -> if (x == path[y]) 0f else 1f }
        val seam = findVerticalSeam(e)
        assertTrue(seam.contentEquals(path), "seam ${seam.toList()} != ${path.toList()}")
        // and it is minimal against brute force over all 8-connected seams on a small random grid
        val rnd = Random(7)
        val small = Img.generate(6, 5) { _, _ -> rnd.nextFloat() }
        fun best(y: Int, x: Int): Double {
            val here = small.at(x, y).toDouble()
            if (y == small.height - 1) return here
            return here + (-1..1).map { x + it }.filter { it in 0 until small.width }.minOf { best(y + 1, it) }
        }
        val brute = (0 until small.width).minOf { best(0, it) }
        val found = findVerticalSeam(small)
        val cost = found.indices.sumOf { small.at(found[it], it).toDouble() }
        assertEquals(brute, cost, 1e-5)
        for (y in 1 until found.size) assertTrue(abs(found[y] - found[y - 1]) <= 1)
    }

    @Test
    fun removedSeamPixelsAreGone() {
        val img = Img.generate(5, 2) { x, y -> (x + 10 * y).toFloat() }
        val out = img.removeVerticalSeam(intArrayOf(1, 4))
        assertEquals(listOf(0f, 2f, 3f, 4f, 10f, 11f, 12f, 13f), out.data.toList())
    }

    @Test
    fun unitCutRemovesOneColumnAndConservesAVerticalAxisCut() {
        val img = Img.generate(8, 3) { x, _ -> x.toFloat() }
        // a vertical axis through the centre of pixel 3 removes exactly pixel 3
        val out = img.removeUnitCut(CutAxis(DoubleArray(4) { 3.5 }))
        assertEquals(listOf(0f, 1f, 2f, 4f, 5f, 6f, 7f), (0 until 7).map { out.at(it, 0) })
        // the general strip resampler agrees with the closed form on a slanted axis
        val slanted = CutAxis(doubleArrayOf(2.2, 3.1, 4.6, 5.0))
        val a = img.removeUnitCut(slanted)
        val b = img.removeStrip(slanted, 1.0, subRows = 64)
        for (i in a.data.indices) assertEquals(a.data[i], b.data[i], 0.02f)
    }

    @Test
    fun calligraphicCutRemovesExactlyNColumns() {
        val img = lineImage(90, 50, 10.0, 80.0)
        val r = img.calligraphicCut(90 - 12)
        assertEquals(78, r.image.width)
        assertEquals(12, r.seams.size)
    }

    @Test
    fun calligraphicCutKeepsAStraightLineThatSeamCarvingBends() {
        // a line too slanted for a seam (148 px across 99 rows, ~1.5 px per row) to follow, so every seam crosses it
        val img = lineImage(160, 100, 6.0, 154.0)
        val before = straightnessRms(img)
        val seam = straightnessRms(img.seamCarve(120).image)
        val cut = straightnessRms(img.calligraphicCut(120).image)
        println("straightness RMS px: original ${"%.3f".format(before)}, seam carved ${"%.3f".format(seam)}, calligraphic ${"%.3f".format(cut)}")
        assertTrue(cut < seam, "calligraphic $cut should be straighter than seam carved $seam")
    }

    @Test
    fun steeredCutFollowsTheAxis() {
        val img = lineImage(100, 60, 20.0, 80.0)
        // cut 10 px along the line's own direction, to its right: the line survives translated, unbent
        val axis = polylineFrom(listOf(Vec2(45f, 0f), Vec2(105f, 60f)))
        val r = img.calligraphicCutAlong(axis, 10.0)
        assertEquals(90, r.image.width)
        assertTrue(straightnessRms(r.image) < 0.3, "steered cut bent the line: ${straightnessRms(r.image)}")
    }
}
