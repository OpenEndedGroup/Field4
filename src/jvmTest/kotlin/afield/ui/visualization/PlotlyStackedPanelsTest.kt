package afield.ui.visualization

import space.kscience.plotly.scatter
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class PlotlyStackedPanelsTest {
    @Test
    fun `stacked panels share log x and own their traces and annotations`() {
        val plot = stackedPanels(
            panelCount = 2,
            logX = true,
            gap = 0.25,
            xAxis = {
                range = 1.0..3.0
                tickvals(listOf(10, 100, 1000))
            },
            yAxis = {
                gridcolor("#123456")
            }
        ) {
            layout { width = 900 }
            panel(0, title = "upper", range = -1.0..1.0, ticks = listOf(-1, 0, 1)) {
                scatter {
                    x.set(listOf(10, 100))
                    y.set(listOf(0.0, 0.5))
                }
            }
            panel(1, title = "lower", range = -2.0..2.0, ticks = listOf(-2, 0, 2)) {
                scatter {
                    x.set(listOf(20, 200))
                    y.set(listOf(-0.5, 1.0))
                }
            }
            annotation(1, ax = -30, ay = -42) {
                text = "peak"
                position(2.0, 0.5)
            }
        }

        val html = plot.toHtml().replace(Regex("\\s+"), "")
        assertContains(html, "\"type\":\"log\"")
        assertContains(html, "\"anchor\":\"y2\"")
        assertContains(html, "\"domain\":[0.625,1.0]")
        assertContains(html, "\"domain\":[0.0,0.375]")
        assertContains(html, "\"title\":\"upper\"")
        assertContains(html, "\"title\":\"lower\"")
        assertContains(html, "\"range\":[-1.0,1.0]")
        assertContains(html, "\"tickvals\":[-1,0,1]")
        assertContains(html, "\"text\":\"peak\"")
        assertContains(html, "\"x\":2.0")
        assertContains(html, "\"y\":0.5")
        assertContains(html, "\"ax\":-30")
        assertContains(html, "\"ay\":-42")
        assertEquals(1, Regex("\"xref\":\"x\"").findAll(html).count())
        assertEquals(1, Regex("\"yref\":\"y2\"").findAll(html).count())
        assertEquals(2, Regex("\"xaxis\":\"x\"").findAll(html).count())
        assertEquals(1, Regex("\"yaxis\":\"y\"").findAll(html).count())
        assertEquals(1, Regex("\"yaxis\":\"y2\"").findAll(html).count())
        assertEquals(2, Regex("\"gridcolor\":\"#123456\"").findAll(html).count())
        assertFalse(html.contains("\"xaxis2\":{"))
    }

    @Test
    fun `invalid panel counts and indices are rejected`() {
        assertFailsWith<IllegalArgumentException> {
            stackedPanels(0) {}
        }
        assertFailsWith<IllegalArgumentException> {
            stackedPanels(1) { panel(1) }
        }
    }
}
