package afield.tools.docs

import com.microsoft.playwright.BrowserType
import com.microsoft.playwright.Page
import com.microsoft.playwright.Playwright
import com.microsoft.playwright.Route
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** When a docs film may take its first frame, read from real output panels in Chromium. */
class FilmOpeningPictureTest {
    private val sliders = "<div class='control-group'><svg width='9' height='9'></svg><input type='range'></div>"
    private val drawing = "<div class='afield-lines-output-shell'><svg width='90' height='60'></svg></div>"

    private fun panels(vararg contents: Pair<String, String>): String = contents.joinToString("") { (channel, html) ->
        """<div class="disclosure" data-channel="$channel"><div class="disclosure-content" style="width:300px;height:80px">$html</div></div>"""
    }

    /** A page with one box, whose panels `show` replaces. */
    private fun withBox(test: (show: (String) -> List<OutputPanel>) -> Unit) = Playwright.create().use { playwright ->
        playwright.chromium().launch(BrowserType.LaunchOptions().setHeadless(true)).use { browser ->
            browser.newPage().use { page ->
                page.route("http://film.test/**") { route ->
                    val body = when {
                        route.request().url().contains("scene=none") -> "<div id='meta'>waiting for data...</div>"
                        route.request().url().contains("/threejs") -> "<div id='meta'>12 ln | 0 tri</div>"
                        else -> "<div class='box'><div class='outputArea'></div></div>"
                    }
                    route.fulfill(Route.FulfillOptions().setContentType("text/html").setBody(body))
                }
                page.navigate("http://film.test/")
                test { html -> show(page, html) }
            }
        }
    }

    private fun show(page: Page, html: String): List<OutputPanel> {
        page.evaluate(
            """html => {
                document.querySelector('.box').uid = 'subject';
                document.querySelector('.outputArea').innerHTML = html;
                for (const panel of document.querySelectorAll('.disclosure')) panel.__disclosureId = panel.dataset.channel;
            }""", html
        )
        return outputPanels(page, "subject")
    }

    private fun opening(now: List<OutputPanel>, before: List<OutputPanel>, channel: String? = null) =
        openingPicture(now, before, channel, relaunched = true)

    /** Hold a film until [wait] lets it go; [tick] passes the time. */
    private fun hold(wait: PictureWait, opening: OpeningPicture, tick: () -> Unit = {}) {
        while (wait.holds(opening)) tick()
    }

    private fun ready(opening: OpeningPicture) = opening.missing.isEmpty() && !opening.unchanged

    @Test
    fun slidersAloneDoNotStartAFilmOfAPicture() = withBox { show ->
        val before = show(panels("controls" to sliders, "main" to "$drawing last"))
        assertFalse(ready(opening(show(panels("controls" to sliders, "main" to "")), before)))
        assertTrue(ready(opening(show(panels("controls" to sliders, "main" to drawing)), before)))
    }

    @Test
    fun aCaptionDoesNotStandInForThePicture() = withBox { show ->
        val before = show(panels("main" to "$drawing last", "status" to "step 90"))
        val opening = opening(show(panels("main" to "", "status" to "step 0")), before)
        assertEquals(listOf("main"), opening.missing)
    }

    @Test
    fun aNamedChannelIsWaitedForAsWellAsThePicture() = withBox { show ->
        val before = show(panels("controls" to sliders, "drape" to "$drawing last", "stats" to "9 ms"))
        fun missing(drape: String, stats: String) =
            opening(show(panels("controls" to sliders, "drape" to drape, "stats" to stats)), before, "stats").missing
        assertEquals(listOf("drape"), missing(drape = "", stats = "1 ms"))
        assertEquals(listOf("stats"), missing(drape = drawing, stats = ""))
        assertEquals(emptyList(), missing(drape = drawing, stats = "1 ms"))
    }

    @Test
    fun aThreeViewCountsOnceItsSceneHasArrived() = withBox { show ->
        val frame = { query: String -> "<iframe src='/threejs$query' width='90' height='60'></iframe>" }
        val before = show(panels("main" to frame("?scene=old"), "status" to "walking"))
        assertEquals(listOf("main"), opening(show(panels("main" to frame("?scene=none"), "status" to "skipping")), before).missing)
        assertTrue(ready(opening(show(panels("main" to frame("?scene=new"), "status" to "skipping")), before)))
    }

    @Test
    fun aBoxWithoutAPictureStartsOnItsOwnPanels() = withBox { show ->
        val text = show(panels("controls" to sliders, "main" to "iteration 90"))
        assertFalse(ready(opening(show(panels("controls" to sliders, "main" to "")), text)))
        assertTrue(ready(opening(show(panels("controls" to sliders, "main" to "iteration 0")), text)))
        // A film of the controls themselves has nothing else to wait for.
        val controls = show(panels("sequencer" to "$sliders last"))
        assertTrue(ready(opening(show(panels("sequencer" to sliders)), controls)))
    }

    @Test
    fun aBoxThatDrawsTheSameEveryRunStartsAfterAShortHoldAndWithoutAWarning() = withBox { show ->
        val before = show(panels("main" to drawing))
        val opening = opening(show(panels("main" to drawing)), before)
        assertTrue(opening.unchanged)
        val wait = PictureWait { 0L }
        hold(wait, opening)
        assertEquals(10, wait.ticks)
        assertNull(opening.warning(Path.of("same.mp4"), wait.ticks))
    }

    @Test
    fun aFilmThatGivesUpWaitingSaysWhatIsMissing() = withBox { show ->
        val before = show(panels("main" to drawing))
        val opening = opening(show(panels("main" to "")), before)
        val wait = PictureWait { 0L }
        hold(wait, opening)
        assertEquals(120, wait.ticks)
        assertTrue("main" in assertNotNull(opening.warning(Path.of("late.mp4"), wait.ticks)))
        // On a slow page the seconds run out first.
        var now = 0L
        val slow = PictureWait { now }
        hold(slow, opening) { now += 250_000_000L }
        assertTrue(slow.ticks in 75..85, "held ${slow.ticks} ticks")
    }
}
