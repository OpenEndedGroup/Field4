package afield.ui.visualization

import afield.document.graph.Box
import afield.document.graph.stopTrackedJobs
import afield.geometry.path.FLine
import afield.graphics.render.fline
import kotlin.test.*

class LinesFramingTest {
    private val shown = mutableListOf<String>()
    private fun box() = Box("framing-${System.nanoTime()}").also { it.output.displayProxy = { _, html -> shown += html.toString() } }

    /** A horizontal stroke from 0 to [right], at height 50: the moving edge of an animation. */
    private fun stroke(right: Double): FLine = fline { moveTo(0.0, 50.0); lineTo(right, 50.0); lineTo(right, 60.0) }

    /** The width the viewer is told to fit, from the wrapper's `data-afield-bounds-w`. */
    private fun fittedWidth(): Double =
        Regex("data-afield-bounds-w=\"([0-9.eE+-]+)\"").find(shown.last())!!.groupValues[1].toDouble()

    private fun <T> animating(value: Boolean, block: () -> T): T {
        val previous = linesDisplayIsAnimation
        linesDisplayIsAnimation = { value }
        try { return block() } finally { linesDisplayIsAnimation = previous }
    }

    @Test fun anAnimationKeepsItsFirstFramingWhileAStaticDisplayFitsItself() {
        val b = box()
        animating(true) {
            b.lines(stroke(100.0), channel = "wave", w = 640.0, h = 300.0)
            assertEquals(100.0, fittedWidth())
            b.lines(stroke(180.0), channel = "wave", w = 640.0, h = 300.0)
            assertEquals(100.0, fittedWidth(), "a frame of the animation keeps the first framing")
        }
        animating(false) {
            b.lines(stroke(180.0), channel = "wave", w = 640.0, h = 300.0)
            assertEquals(180.0, fittedWidth(), "a slider redraw (off the Runloop) fits itself, as before")
        }
        animating(true) {
            b.lines(stroke(40.0), channel = "wave", w = 640.0, h = 300.0)
            assertEquals(180.0, fittedWidth(), "the animation holds the most recent fitted framing")
            b.lines(stroke(40.0), channel = "other", w = 640.0, h = 300.0)
            assertEquals(40.0, fittedWidth(), "each channel has its own framing")
        }
    }

    @Test fun stoppingTheBoxReleasesAHeldFraming() {
        val b = box()
        animating(true) {
            b.lines(stroke(100.0), channel = "wave", w = 640.0, h = 300.0)
            b.stopTrackedJobs()
            b.lines(stroke(150.0), channel = "wave", w = 640.0, h = 300.0)
            assertEquals(150.0, fittedWidth(), "a relaunch (or Reset: figures) frames afresh")
        }
    }

    @Test fun fitHoldAndFixedAreExplicit() {
        val b = box()
        animating(true) {
            b.lines(stroke(100.0), channel = "a", w = 640.0, h = 300.0, framing = LinesFraming.Fit)
            b.lines(stroke(170.0), channel = "a", w = 640.0, h = 300.0, framing = LinesFraming.Fit)
            assertEquals(170.0, fittedWidth())
            b.lines(stroke(10.0), channel = "f", w = 640.0, h = 300.0, framing = LinesFraming.fixed(0.0, 0.0, 640.0, 300.0))
            assertEquals(640.0, fittedWidth())
        }
        animating(false) {
            b.lines(stroke(100.0), channel = "h", w = 640.0, h = 300.0, framing = LinesFraming.Hold)
            b.lines(stroke(300.0), channel = "h", w = 640.0, h = 300.0, framing = LinesFraming.Hold)
            assertEquals(100.0, fittedWidth(), "Hold keeps the first framing even for a slider redraw")
        }
    }

    /** The first point of the drawn path, in the coordinates of the bounds the viewer fits. */
    private fun drawnStart(): Pair<Double, Double> {
        val html = shown.last()
        fun pair(pattern: String) = Regex(pattern).find(html)?.let { it.groupValues[1].toDouble() to it.groupValues[2].toDouble() }
        val path = assertNotNull(pair("""<path[^>]*\bd="M\s*([0-9.eE+-]+)[ ,]+([0-9.eE+-]+)"""), html)
        val shift = pair("""translate\(([0-9.eE+-]+)[ ,]+([0-9.eE+-]+)\)""") ?: (0.0 to 0.0)
        val origin = assertNotNull(pair("""bounds-x="([^"]+)" data-afield-bounds-y="([^"]+)""""), html)
        return path.first + shift.first - origin.first to path.second + shift.second - origin.second
    }

    @Test fun thePanelTakesThePicturesSizeOnlyWhenAsked() {
        val b = box()
        b.lines(stroke(100.0), channel = "slide", w = 560.0, h = 480.0)
        assertFalse("data-afield-figure-width" in shown.last(), "by default the picture fits the panel")
        b.lines(listOf(stroke(100.0)), channel = "slide", w = 560.0, h = 480.0, sizePanel = true)
        assertTrue("""data-afield-figure-width="560""" in shown.last() && """data-afield-figure-height="480""" in shown.last())
    }

    @Test fun aFixedFrameHoldsTheDrawingStillWithoutAWidthOrHeight() {
        val b = box()
        // (100, 100) is 120, 130 into the frame; at 2.5 radians and 4 the hand leaves the frame.
        val frame = LinesFraming.fixed(-20.0, -30.0, 200.0, 200.0)
        for (length in listOf(60.0, 400.0)) for (angle in listOf(0.0, 1.0, 2.5, 4.0, 5.5)) {
            val hand = fline { moveTo(100.0, 100.0); lineTo(100 + length * kotlin.math.cos(angle), 100 + length * kotlin.math.sin(angle)) }
            fun check(what: String) {
                val (x, y) = drawnStart()
                assertEquals(120.0, x, 1e-3, "$what, length $length, angle $angle")
                assertEquals(130.0, y, 1e-3, "$what, length $length, angle $angle")
                assertEquals(200.0, fittedWidth())
            }
            b.lines(hand, framing = frame); check("vararg")
            val unsized = shown.last()
            b.lines(hand, w = 200.0, h = 200.0, framing = frame); check("with w and h")
            assertEquals(shown.last(), unsized, "leaving out w and h means the frame's own size")
            b.lines(listOf(hand), w = 200.0, framing = frame); check("list, only w")
            b.lines(mapOf("a" to listOf(hand)), framing = frame); check("map")
            b.lines(mapOf("a" to listOf(hand)), splitByChannel = true, framing = frame); check("split map")
        }
    }

    @Test fun aHeldFrameHoldsTheDrawingStillWithoutAWidthOrHeight() {
        fun hand(angle: Double) = fline { moveTo(100.0, 100.0); lineTo(100 + 60 * kotlin.math.cos(angle), 100 + 60 * kotlin.math.sin(angle)) }
        // The hand starts flat, so the held frame has no height, or on a slant, so it has both.
        for (start in listOf(0.0, 4.0)) for ((animation, framing) in listOf(true to LinesFraming.Auto, false to LinesFraming.Hold)) {
            val b = box()
            animating(animation) {
                b.lines(hand(start), framing = framing)
                val (x, y) = drawnStart()
                for (angle in listOf(1.0, 2.5, 4.0, 5.5)) {
                    b.lines(hand(angle), framing = framing)
                    val (nextX, nextY) = drawnStart()
                    assertEquals(x, nextX, 1e-3, "$framing from $start, angle $angle")
                    assertEquals(y, nextY, 1e-3, "$framing from $start, angle $angle")
                }
            }
        }
    }

    @Test fun aHeldFramingAlsoHoldsAFitToSizeScale() {
        val b = box()
        animating(true) {
            b.lines(stroke(100.0), channel = "s", w = 640.0, h = 300.0, fitToSize = true)
            val first = fittedWidth()
            b.lines(stroke(200.0), channel = "s", w = 640.0, h = 300.0, fitToSize = true)
            assertEquals(first, fittedWidth(), 1e-6)
        }
    }

    /**
     * Raw coordinates past the w×h canvas still draw: the SVG is overflow:visible, and Skia's cull
     * used to drop a path wholly outside the canvas, leaving an empty `<svg/>` (the pen video's
     * LPC continuation at x 934..1121 in a 900-wide figure).
     */
    @Test fun aLineWhollyOutsideTheCanvasIsStillDrawn() {
        for (line in listOf(
            fline { moveTo(950.0, 50.0); lineTo(1100.0, 60.0) },
            fline { moveTo(-300.0, -40.0); lineTo(-100.0, -20.0) },
        )) {
            val svg = drawToSVG(listOf(line), 900.0, 160.0)
            assertTrue(Regex("<path").containsMatchIn(svg), "no path drawn: $svg")
            assertTrue("width=\"900\"" in svg && "height=\"160\"" in svg, "root keeps w×h: $svg")
        }
        val b = box()
        b.lines(fline { moveTo(950.0, 50.0); lineTo(1100.0, 60.0) }, w = 900.0, h = 160.0)
        assertTrue("<path" in shown.last(), shown.last())
    }

    @Test fun aLineInsideTheCanvasRendersAsBefore() {
        val svg = drawToSVG(listOf(fline { moveTo(10.0, 10.0); lineTo(100.0, 60.0) }), 900.0, 160.0)
        assertFalse("<g transform=\"translate" in svg, svg)
        assertTrue("<path" in svg)
    }
}
