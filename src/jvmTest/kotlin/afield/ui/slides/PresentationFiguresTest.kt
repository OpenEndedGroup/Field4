package afield.ui.slides

import afield.document.graph.Box
import afield.ui.output.controlGroup
import afield.ui.output.setControl
import kotlinx.coroutines.runBlocking
import kotlinx.html.*
import kotlin.test.*

class PresentationFiguresTest {
    /** Launch and stop as the deck asks, without a Kotlin engine: a launched box is "running". */
    private class FakeRunner(val boxes: List<Box>) : FigureRunner {
        val running = mutableSetOf<String>()
        val launches = mutableListOf<String>()
        val stops = mutableListOf<String>()
        override fun box(host: Box, uid: String) = boxes.firstOrNull { it.id == uid }
        override fun isRunning(box: Box) = box.id in running
        override fun launch(boxes: List<Box>) { boxes.forEach { running += it.id; launches += it.name } }
        override fun stop(box: Box) { running -= box.id; stops += box.name }
    }

    private fun session(): afield.app.server.SessionInformation {
        val label = "figures-${System.nanoTime()}"
        val root = Box("$label-root")
        return afield.app.server.SessionInformation(filename = "<$label>", documentName = label, root = root, ephemeral = true)
            .also { root.inside = it; it.loading = false }
    }

    private fun afield.app.server.SessionInformation.box(name: String): Box =
        Box("$name-${System.nanoTime()}").also {
            it.inside = this
            boxes[it.id] = it
            it.name = name
            it.output.displayProxy = { _, _ -> }
        }

    /** A deck box and figure boxes called [names], in one document. */
    private fun deck(vararg names: String): Pair<Box, List<Box>> {
        val s = session()
        return s.box("deck") to names.map { s.box(it) }
    }

    private fun Box.toneControls(seen: MutableList<Double>) = controlGroup("controls") {
        slider("frequency", 100.0, 1000.0, initialValue = 220.0) { seen += it }
    }

    @Test fun aFigureSlotNamesItsBoxAndATypoFailsTheBuild() {
        val (host, figures) = deck("tone")
        val show = host.presentation {
            step("Tone") { audience { +"# A sine wave".md; figure("tone", "main", caption = "Drag the slider") } }
        }
        runBlocking { show.command("start") }
        val content = show.presentationState()!!.content!!
        val figure = content.figures.single()
        assertEquals(figures[0].id, figure.box)
        assertEquals("tone", figure.name)
        assertEquals(listOf("main"), figure.channels)
        assertTrue("data-field-figure=\"${figure.id}\"" in content.html)
        assertTrue("Drag the slider" in content.html)
        assertTrue("tone" in PresentationSearch.text(show.steps[0]))
        assertFailsWith<IllegalArgumentException> { host.presentation { step("Typo") { audience { figure("tome") } } } }
        host.inside.box("tone")
        assertFailsWith<IllegalArgumentException> { host.presentation { step("Twice") { audience { figure("tone") } } } }
    }

    @Test fun stepsAndCuesSetControlsOnEveryNavigationButRefreshLeavesTheAudiencesValue() = runBlocking {
        val (host, figures) = deck("tone")
        val tone = figures[0]
        val seen = mutableListOf<Double>()
        tone.toneControls(seen)
        val show = host.presentation {
            step("Low", id = "low") {
                audience { figure("tone") }
                control("tone", "frequency", 440.0)
                cue("Higher") { control("tone", "frequency", 880.0) }
            }
            step("Elsewhere", id = "elsewhere") { audienceMarkdown("# No figure") }
        }
        show.figureStage.runner = FakeRunner(figures)
        show.command("start")
        assertEquals(440.0, seen.last())
        show.command("next")
        assertEquals(880.0, seen.last())
        show.command("previous")
        assertEquals(440.0, seen.last())
        assertTrue(tone.setControl("frequency", 500.0))
        show.command("refresh")
        assertEquals(500.0, seen.last())
        show.command("next")
        assertEquals(880.0, seen.last())
        show.command("next")
        assertEquals(1, show.currentStepIndex)
        tone.setControl("frequency", 300.0)
        show.command("refresh")
        assertEquals(300.0, seen.last(), "a step that declares no value leaves the control alone")
        show.command("previous")
        assertEquals(880.0, seen.last(), "Back to the cue applies the step's value and then the cue's")
        assertFalse(tone.setControl("missing", 1.0))
    }

    /**
     * A step that sets a checkbox the control already shows ticked must still reach the box: a new run
     * holds its variable at its initial value however the control remembers being. Seen in the cameras
     * deck, where a "fixed exposure" checkbox read ticked over a picture drawn without it.
     */
    @Test fun setControlRunsTheCallbackEvenWhenTheValueIsUnchanged() {
        val (_, figures) = deck("camera")
        val camera = figures[0]
        val ticks = mutableListOf<Boolean>()
        val moves = mutableListOf<Double>()
        camera.controlGroup("controls") {
            checkbox("fixed exposure") { ticks += it }
            slider("hole", 0.0, 1.0, initialValue = 0.5) { moves += it }
        }
        assertTrue(camera.setControl("fixed exposure", true))
        assertTrue(camera.setControl("fixed exposure", true))
        assertEquals(listOf(true, true), ticks, "the second, unchanged, setting still runs the callback")
        assertTrue(camera.setControl("hole", 0.5))
        assertEquals(listOf(0.5), moves, "a slider set to the value it shows runs its callback too")
    }

    @Test fun aControlOnAFigureTheDeckLaunchesWaitsForTheNewRunsControls() = runBlocking {
        // The box ran once before (its controls are still registered), and launching it again is
        // asynchronous. The step's value must reach the new run, not the old run's control that the
        // new run is about to replace with its own initial value.
        val (host, figures) = deck("tone")
        val tone = figures[0]
        val oldRun = mutableListOf<Double>()
        val newRun = mutableListOf<Double>()
        tone.toneControls(oldRun)
        val runner = object : FigureRunner by FakeRunner(figures) {
            override fun launch(boxes: List<Box>) {}
            override fun controlRegistration(box: Box, channel: String, label: String): Any? =
                afield.ui.output.controlRegistration(box, channel, label)
        }
        val show = host.presentation {
            step("Low") { audience { figure("tone") }; control("tone", "frequency", 440.0) }
        }
        show.figureStage.runner = runner
        show.command("start")
        assertFalse(440.0 in oldRun, "the old run's control is left alone")
        tone.toneControls(newRun)
        val deadline = System.currentTimeMillis() + 5_000
        while (440.0 !in newRun && System.currentTimeMillis() < deadline) kotlinx.coroutines.delay(50)
        assertEquals(440.0, newRun.last(), "the new run gets the step's value once it has drawn its slider")
        assertFalse(440.0 in oldRun)
        show.command("stop")
    }

    /**
     * A new run registers its slider's callback while it is still building its control group, and
     * only then shows the group with the value it was built with. A step's value applied in between
     * would move the old group and then be drawn over: the slider would read the old value while the
     * box ran with the new one (seen in the cameras deck: "focus distance 9.999", "sharp at 4.0").
     */
    @Test fun aControlWaitsUntilTheNewRunHasShownItsControls() = runBlocking {
        val (host, figures) = deck("tone")
        val tone = figures[0]
        val oldRun = mutableListOf<Double>()
        tone.controlGroup("controls") { slider("frequency", 100.0, 1000.0, initialValue = 900.0) { oldRun += it } }
        val runner = object : FigureRunner by FakeRunner(figures) {
            override fun launch(boxes: List<Box>) {}
            override fun controlRegistration(box: Box, channel: String, label: String): Any? =
                afield.ui.output.controlRegistration(box, channel, label)
        }
        val show = host.presentation {
            step("Low") { audience { figure("tone") }; control("tone", "frequency", 440.0) }
        }
        show.figureStage.runner = runner
        show.command("start")
        val registered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val newRun = java.util.Collections.synchronizedList(mutableListOf<Double>())
        val build = Thread {
            tone.controlGroup("controls") {
                slider("frequency", 100.0, 1000.0, initialValue = 900.0) { newRun += it }
                registered.countDown()
                release.await()
            }
        }.apply { start() }
        registered.await()
        kotlinx.coroutines.delay(700)
        assertFalse(440.0 in newRun, "nothing is applied while the new run is still building its group")
        release.countDown()
        build.join()
        val deadline = System.currentTimeMillis() + 5_000
        while (440.0 !in newRun && System.currentTimeMillis() < deadline) kotlinx.coroutines.delay(50)
        assertEquals(440.0, newRun.last(), "the new run gets the step's value once its group is shown")
        val shown = afield.ui.output.controlGroupControlsWithKeys(tone, "controls").single().second
        assertEquals(440.0, shown.value, "and the slider it shows reads that value")
        show.command("stop")
    }

    /** The same wait for a figure that has never run: its slider exists a moment before its panel is drawn. */
    @Test fun aControlWaitsUntilAFirstRunHasShownItsControls() = runBlocking {
        val (host, figures) = deck("tone")
        val tone = figures[0]
        val runner = object : FigureRunner by FakeRunner(figures) {
            override fun launch(boxes: List<Box>) {}
            override fun controlRegistration(box: Box, channel: String, label: String): Any? =
                afield.ui.output.controlRegistration(box, channel, label)
        }
        val show = host.presentation {
            step("Low") { audience { figure("tone") }; control("tone", "frequency", 440.0) }
        }
        show.figureStage.runner = runner
        show.command("start")
        val run = java.util.Collections.synchronizedList(mutableListOf<Double>())
        val atDisplay = java.util.Collections.synchronizedList(mutableListOf<Double>())
        // The display is the step after registration: hold it, and see that nothing is set meanwhile.
        tone.output.displayProxy = { _, _ -> Thread.sleep(500); atDisplay += run }
        tone.controlGroup("controls") { slider("frequency", 100.0, 1000.0, initialValue = 900.0) { run += it } }
        assertEquals(emptyList<Double>(), atDisplay.toList(), "nothing is applied before the group is drawn")
        val deadline = System.currentTimeMillis() + 5_000
        while (440.0 !in run && System.currentTimeMillis() < deadline) kotlinx.coroutines.delay(50)
        assertEquals(440.0, run.lastOrNull(), "the first run gets the step's value once its group is shown")
        show.command("stop")
    }

    /**
     * The Lights deck's additive figure: the slide turns "blue" off, a cue turns it on. The figure had
     * been ticked before, so its relaunched run showed a stale tick; the step's "off" landed while the
     * new run was building, the group was then drawn ticked over a box without blue, and the cue's "on"
     * matched what the panel claimed and did nothing. Blue never came on. Now the step waits for the
     * shown group, and the cue reaches the box.
     */
    @Test fun aLaterCueMatchingAStaleTickStillTurnsItOn() = runBlocking {
        val (host, figures) = deck("additive")
        val additive = figures[0]
        var blue = false
        additive.controlGroup("controls") { checkbox("blue") { blue = it } }
        additive.setControl("blue", true)                     // ticked in an earlier visit
        val runner = object : FigureRunner by FakeRunner(figures) {
            override fun launch(boxes: List<Box>) {}
            override fun controlRegistration(box: Box, channel: String, label: String): Any? =
                afield.ui.output.controlRegistration(box, channel, label)
        }
        val show = host.presentation {
            step("Red and green") {
                audience { figure("additive") }
                control("additive", "blue", false)
                cue("Add blue") { control("additive", "blue", true) }
            }
        }
        show.figureStage.runner = runner
        show.command("start")
        // The relaunched run: its variable starts off, the checkbox restores its remembered tick.
        val registered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val build = Thread {
            blue = false
            additive.controlGroup("controls") {
                checkbox("blue") { blue = it }
                registered.countDown()
                release.await()
            }
        }.apply { start() }
        registered.await()
        kotlinx.coroutines.delay(400)
        release.countDown()
        build.join()
        val deadline = System.currentTimeMillis() + 5_000
        fun shown() = afield.ui.output.controlGroupControlsWithKeys(additive, "controls").single().second.checked
        while ((blue || shown() != false) && System.currentTimeMillis() < deadline) kotlinx.coroutines.delay(50)
        assertEquals(false, shown(), "the step's off is applied to the group the new run shows")
        assertFalse(blue)
        show.command("next")
        assertTrue(blue, "the cue's on reaches the box")
        assertEquals(true, shown())
        show.command("stop")
    }

    @Test fun figuresRunWhileTheirSlideIsUpAndAHandLaunchedBoxIsLeftAlone() = runBlocking {
        val (host, figures) = deck("tone", "wave", "clock")
        val runner = FakeRunner(figures)
        runner.running += figures[2].id
        val show = host.presentation {
            step("Tone") { audience { figure("tone"); figure("clock") } }
            step("Wave") { audience { figure("wave") } }
            step("Tone again") { audience { figure("tone") } }
            step("Plain") { audienceMarkdown("# Words") }
        }
        show.figureStage.runner = runner
        show.command("start")
        assertEquals(listOf("tone"), runner.launches, "clock was already running")
        show.command("next")
        assertEquals(listOf("tone", "wave"), runner.launches)
        assertEquals(listOf("tone"), runner.stops)
        show.command("next")
        assertEquals(listOf("tone", "wave", "tone"), runner.launches, "the deck stopped tone, so it runs again")
        assertEquals(listOf("tone", "wave"), runner.stops)
        show.command("next")
        show.command("stop")
        assertEquals(listOf("tone", "wave", "tone"), runner.stops)
        assertTrue(figures[2].id in runner.running, "a box launched by hand keeps running")
    }

    @Test fun runningTheDeckAgainTakesOverItsFiguresButNotAHandLaunchedBox() = runBlocking {
        val (host, figures) = deck("tone", "wave", "clock")
        val runner = FakeRunner(figures)
        runner.running += figures[2].id
        fun build() = host.presentation {
            step("Tone") { audience { figure("tone"); figure("clock") } }
            step("Wave") { audience { figure("wave") } }
        }.also { it.figureStage.runner = runner }
        val first = build()
        first.command("start")
        val second = build()
        second.goToStep(0)
        assertEquals(listOf("tone"), runner.launches, "tone is still running, so it is not launched again")
        second.command("next")
        assertEquals(listOf("tone"), runner.stops, "the new talk stops the figure the old one launched")
        val third = build()
        third.goToStep(1)
        third.command("stop")
        assertEquals(listOf("tone", "wave"), runner.stops)
        first.command("stop")
        second.command("stop")
        assertEquals(listOf("tone", "wave"), runner.stops, "a talk that handed its figures over no longer stops them")
        assertEquals(setOf(figures[2].id), runner.running, "a box launched by hand keeps running")
    }

    @Test fun aFigureStillCompilingWhenItsSlideGoesByIsStopped() = runBlocking {
        val (host, figures) = deck("tone", "wave")
        val stops = mutableListOf<String>()
        // Field's own idea of running, with a launch that has only got as far as compiling.
        val runner = object : FigureRunner by FieldFigureRunner {
            override fun box(host: Box, uid: String) = figures.firstOrNull { it.id == uid }
            override fun launch(boxes: List<Box>) = boxes.forEach {
                it.currentRunningStates["default"] = afield.document.graph.RunningState(1, "launching")
            }
            override fun stop(box: Box) { box.currentRunningStates.clear(); stops += box.name }
        }
        val show = host.presentation {
            step("Tone") { audience { figure("tone") } }
            step("Wave") { audience { figure("wave") } }
        }
        show.figureStage.runner = runner
        show.command("start")
        show.command("next")
        assertEquals(listOf("tone"), stops)
        show.command("stop")
        assertEquals(listOf("tone", "wave"), stops)
    }

    @Test fun resetFiguresForgetsRememberedValuesAndRunsTheSlideAgain() = runBlocking {
        val (host, figures) = deck("tone")
        val tone = figures[0]
        val seen = mutableListOf<Double>()
        tone.toneControls(seen)
        val runner = object : FigureRunner by FakeRunner(figures) {
            var relaunched = 0
            override fun launch(boxes: List<Box>) { relaunched++; boxes.forEach { it.toneControls(seen) } }
        }
        val show = host.presentation {
            step("Tone") { audience { figure("tone") }; cue("Higher") { control("tone", "frequency", 880.0) } }
        }
        show.figureStage.runner = runner
        show.command("start")
        assertEquals("figures", show.presentationState()!!.checkpoint)
        show.command("next")
        tone.setControl("frequency", 600.0)
        tone.toneControls(seen)
        assertEquals(600.0, seen.last(), "a rerun keeps the audience's value")
        show.command("reset-checkpoint")
        assertEquals(0, show.currentCueIndex)
        assertEquals(220.0, afield.ui.output.controllerControlsForBox(tone.id).single().value,
            "after a reset the figure starts at its initial value")
        assertTrue(runner.relaunched >= 1)
    }

    @Test fun figureIsTheLiveFigureEvenWithKotlinxHtmlImported() = runBlocking {
        // kotlinx.html has its own figure(classes) builder; box code imports kotlinx.html.*, and a
        // slide written `figure("tone")` once silently became an empty <figure class="tone">.
        val (host, figures) = deck("tone")
        val show = host.presentation { step("Bleed") { audience { +"## A heading".md; figure("tone") } } }
        show.figureStage.runner = FakeRunner(figures)
        show.command("start")
        val content = show.presentationState()!!.content!!
        assertEquals(figures[0].id, content.figures.single().box)
        assertTrue("field-live-figure" in content.html && "class=\"tone\"" !in content.html)
    }

    @Test fun aRevealOverAFigureKeepsItLive() = runBlocking {
        val (host, _) = deck("tone")
        val show = host.presentation {
            step("Tone") {
                audience { figureBeside("tone") { +"# Listen".md } }
                reveal("Why") { +"Pitch is how often the wave repeats.".md }
            }
        }
        show.figureStage.runner = FakeRunner(emptyList())
        show.command("start")
        show.command("next")
        val content = show.presentationState()!!.content!!
        assertEquals(1, content.figures.size)
        assertTrue("field-figure-beside" in content.html && "how often" in content.html)
    }

    /** A figure whose output overflows its area (an editable drawing) is fitted whole, not cropped. */
    @Test fun aFigureFitsItsOverflowNotJustItsArea() {
        val fitted = afield.app.protocol.figureFitZoom(520.0, 382.0, 520.0, 382.0, 552.0, 510.0)!!
        assertEquals(552.0 / 520 * 0.96, fitted, 1e-9)
        val wide = afield.app.protocol.figureFitZoom(520.0, 382.0, 699.0, 382.0, 552.0, 510.0)!!
        assertEquals(552.0 / 699 * 0.96, wide, 1e-9, "the zoom must fit the 699 px drawing that overflows a 520 px area")
        assertNull(afield.app.protocol.figureFitZoom(0.0, 0.0, 0.0, 0.0, 552.0, 510.0), "an area with no size yet has no zoom")
        assertEquals(4.0, afield.app.protocol.figureFitZoom(10.0, 10.0, 10.0, 10.0, 1000.0, 1000.0))
    }

    /**
     * The fit runs four times a second on a live figure page, so it must be idempotent. A layout in
     * which content sized to its container grows with the box (the Sound deck's pluck) used to
     * ratchet: widening the box to the overflow made the overflow wider on the next pass.
     */
    @Test fun theFigureFitIsIdempotentWhereWideningTheBoxRatcheted() {
        // Area 520 wide; its drawing is 40 px wider than whatever the box is laid out at.
        fun layout(boxMinWidth: Double): Pair<Double, Double> {
            val area = maxOf(520.0, boxMinWidth)
            return area to area + 40
        }
        var boxMinWidth = 0.0
        val oldWay = (1..20).map {
            val (offset, scroll) = layout(boxMinWidth)
            if (scroll > offset) boxMinWidth = scroll
            afield.app.protocol.figureFitZoom(offset, 382.0, scroll, 382.0, 552.0, 510.0)!!
        }
        assertTrue(oldWay.last() < oldWay.first() * 0.5, "the min-width approach shrinks the figure every pass")

        val fits = (1..20).map {
            val (offset, scroll) = layout(0.0)     // figureFit writes no layout
            afield.app.protocol.figureFit(offset, 382.0, scroll, 382.0, 552.0, 510.0)!!
        }
        assertEquals(1, fits.distinct().size, "the same fit every pass")
        assertEquals(552.0 / 560 * 0.96, fits.first().zoom, 1e-9)
        assertEquals(-20.0, fits.first().shiftX, 1e-9, "centred: half the 40 px overflow")
        assertEquals(0.0, fits.first().shiftY)
    }
}
