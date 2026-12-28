package afield.geometry.path

import afield.app.protocol.Rect
import afield.graphics.render.circle
import afield.graphics.render.filled
import afield.graphics.render.rect
import afield.graphics.render.thickness
import afield.math.linalg.Vec2
import afield.ui.visualization.drawToSVGPage
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class BarrierGridTest {

    private val page = Rect(10.0, 20.0, 120.0, 100.0)

    /** A disc going round the page, one place for each of [n] frames. */
    private fun discs(n: Int) = List(n) { k ->
        val a = 2 * PI * k / n
        listOf(FLine().circle(70 + 30 * cos(a), 70 + 25 * sin(a), 14.0).apply { filled = true })
    }

    private fun covered(line: FLine) = abs(line.area2D()).toDouble()

    /** Every point of the line; a `Close` has none of its own. */
    private fun corners(line: FLine) = line.nodes.flatMap { it.storage }.map { it.x to it.y }

    private fun inside(line: FLine, x: Double, y: Double) = line.contains2D(Vec2(x.toFloat(), y.toFloat()), FLineFillRule.NON_ZERO)

    @Test
    fun stripesFillTheAreaAndRepeatEveryPitch() {
        val sheet = stripes(page, pitch = 4.0, width = 1.0)
        assertEquals(30, sheet.nodes.count { it is FLine.MoveTo })
        assertEquals(30 * 100.0, covered(sheet), 0.1)
        val b = sheet.fast2DBounds()
        assertEquals(10.0, b.x, 1e-4)
        assertEquals(20.0, b.y, 1e-4)
        for (shift in listOf(-9.3, -4.0, 0.7, 3.5, 11.0)) {
            val moved = stripes(page, 4.0, 1.0, shift)
            assertEquals(3000.0, covered(moved), 0.2, "shift $shift")
            val again = stripes(page, 4.0, 1.0, shift + 4.0)
            assertEquals(corners(moved), corners(again), "shift $shift")
        }
    }

    @Test
    fun aSlitOverStripKShowsDrawingKAndNoOther() {
        val frames = discs(6)
        val grid = barrierGrid(frames, strip = 0.8, area = page)
        assertEquals(4.8, grid.period, 1e-9)
        for (k in 0 until 6) {
            val seen = grid.seen(k.toDouble())
            var own = 0
            var ghosts = 0
            for (row in 0 until 50) for (column in 0 until 25) {
                // The middle of a slit: everything there comes from drawing k.
                val x = page.x + (k + 0.5) * 0.8 + column * 4.8
                val y = page.y + row * 2.0 + 0.37
                val wanted = inside(frames[k].single(), x, y)
                if (inside(seen, x, y) != wanted) ghosts++
                if (wanted) own++
            }
            assertTrue(own > 50, "drawing $k should be seen, at $own places")
            assertEquals(0, ghosts, "drawing $k")
            // A sixth of the disc is printed, to within the strip its edges fall in.
            assertEquals(PI * 14 * 14 / 6, covered(seen), 14.0, "drawing $k")
        }
    }

    @Test
    fun theBarsHideEverythingTheSlitsDoNotShow() {
        val grid = barrierGrid(discs(5), strip = 1.0, area = page)
        for (at in listOf(0.0, 1.0, 2.5, 4.9, -3.0)) {
            val bars = grid.bars(at)
            assertEquals(page.w * page.h * 4 / 5, covered(bars), 1.0, "at $at")
            val hidden = covered(grid.picture.byIntersectionWith(bars))
            assertEquals(covered(grid.picture), hidden + covered(grid.seen(at)), 2.0, "at $at")
        }
        assertEquals(covered(grid.seen(1.0)), covered(grid.seen(6.0)), 0.05)
    }

    @Test
    fun aNarrowSlitShowsLessOfTheNextDrawing() {
        // Two drawings with nothing in common: the left half of the page, then the right.
        val left = FLine().rect(10, 20, 60, 100).apply { filled = true }
        val right = FLine().rect(70, 20, 60, 100).apply { filled = true }
        val grid = barrierGrid(listOf(listOf(left), listOf(right)), strip = 1.0, area = page)
        fun ghost(slit: Double) = grid.seen(0.2, slit).let { covered(it.byIntersectionWith(right)) / covered(it) }
        assertEquals(0.2, ghost(1.0), 0.02)
        assertEquals(0.0, ghost(0.5), 0.001)
    }

    @Test
    fun strokesAreCutAtTheThicknessTheyAreDrawnWith() {
        val stroke = FLine().moveTo(10, 70).lineTo(130, 70).apply { thickness = 8.0 }
        val grid = barrierGrid(listOf(listOf(stroke), emptyList()), strip = 2.0, area = page)
        assertEquals(120.0 * 8 / 2, covered(grid.picture), 5.0)
        assertEquals(0.0, covered(grid.seen(1.0)), 1e-6)
    }

    @Test
    fun aSheetToPrintLinesUpWithThePicture() {
        val grid = barrierGrid(discs(6), strip = 0.8, area = page)
        val wide = grid.bars(at = 2.0, over = Rect(page.x - 7.0, page.y - 5.0, page.w + 14.0, page.h + 10.0))
        for (column in 0 until 25) {
            val slit = page.x + 2.5 * 0.8 + column * 4.8
            assertTrue(!inside(wide, slit, 60.0), "a slit at $slit")
            assertTrue(inside(wide, slit + 0.5, 60.0) && inside(wide, slit - 0.5, 60.0), "bars beside $slit")
        }
        // An uncoloured line is written in white, which prints as nothing.
        assertTrue("white" !in drawToSVGPage(listOf(wide), 140.0, 130.0))
    }

    @Test
    fun thePageIsWrittenInMillimetres() {
        val svg = drawToSVGPage(listOf(barrierGrid(discs(4), strip = 1.0, area = page).picture), 140.0, 130.0)
        val root = Regex("<svg\\b[^>]*>").find(svg)!!.value
        assertTrue("width=\"140mm\"" in root && "height=\"130mm\"" in root && "viewBox=\"0 0 140 130\"" in root, root)
        assertEquals(1, Regex("\\bwidth=").findAll(root).count(), root)
        assertEquals(1, Regex("\\bheight=").findAll(root).count(), root)
    }

    @Test
    fun refusesWhatItCannotCut() {
        assertFailsWith<IllegalArgumentException> { barrierGrid(emptyList(), 1.0) }
        assertFailsWith<IllegalArgumentException> { barrierGrid(discs(2), 0.0) }
        assertFailsWith<IllegalArgumentException> { barrierGrid(listOf(emptyList()), 1.0) }
        assertFailsWith<IllegalArgumentException> { stripes(page, 0.0) }
    }
}
