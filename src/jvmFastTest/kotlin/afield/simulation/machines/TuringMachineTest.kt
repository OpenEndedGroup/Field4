package afield.simulation.machines

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TuringMachineTest {
    @Test fun notationRoundTrips() {
        for (k in BusyBeavers.champions + BusyBeavers.antihydra) {
            assertEquals(k.notation, k.machine.notation)
        }
        assertEquals("1RB0LZ_1LA1RZ", turingMachine("1RB1LB_1LA1RZ").withTransition(0, 1, "0LZ").notation)
    }

    @Test fun smallChampionsByDirectSimulation() {
        for (k in listOf(BusyBeavers.bb2, BusyBeavers.bb3, BusyBeavers.bb4)) {
            val r = runTuring(k.machine, 10_000)
            assertTrue(r.halted, k.name)
            assertEquals(k.steps, r.steps, k.name)
            assertEquals(k.ones, r.ones, k.name)
        }
    }

    @Test fun championsByAcceleratedSimulation() {
        for (k in BusyBeavers.champions) for (block in 1..4) {
            val r = runTuringAccelerated(k.machine, block)
            assertTrue(r.halted, "${k.name} block $block")
            assertEquals(k.steps, r.steps, "${k.name} block $block")
            assertEquals(k.ones, r.ones, "${k.name} block $block")
        }
    }

    @Test fun bb5MacroRunTakesFarFewerMovesThanSteps() {
        val r = runTuringAccelerated(BusyBeavers.bb5.machine, 3)
        assertEquals(47_176_870L, r.steps)
        assertEquals(4098L, r.ones)
        assertTrue(r.macroSteps * 100 < r.steps, "macro steps ${r.macroSteps}")
    }

    @Test fun bb5DirectSimulationAgrees() {
        val r = runTuring(BusyBeavers.bb5.machine, 50_000_000)
        assertTrue(r.halted)
        assertEquals(47_176_870L, r.steps)
        assertEquals(4098L, r.ones)
    }

    @Test fun antihydraRunsOn() {
        val r = runTuringAccelerated(BusyBeavers.antihydra.machine, 2, maxSteps = 1_000_000)
        assertFalse(r.halted)
    }

    @Test fun diagramMarksTheHead() {
        val g = spaceTimeDiagram(BusyBeavers.bb2.machine, 6)
        assertEquals(7, g.height)
        // Row 0 is a blank tape with the head in state A (code 2).
        assertEquals(1, g.cells.take(g.width).count { it == 2 })
        // The last row is the halted tape: four 1s and no head.
        assertEquals(4, g.cells.drop(6 * g.width).count { it == 1 })
    }

    @Test fun historyCoversTheBb5Run() {
        val h = spaceTimeHistory(BusyBeavers.bb5.machine, 50_000_000, rows = 50, columns = 100)
        assertEquals(47_176_870L, h.stepsTaken)
        assertEquals(4098L, h.onesAt.last())
        assertEquals(100, h.img.width)
    }

    @Test fun macroTapeMatchesDirectTape() {
        for (k in listOf(BusyBeavers.bb3, BusyBeavers.bb4)) for (block in 1..3) {
            val macro = MacroRun(k.machine, block)
            macro.run()
            val direct = TuringRun(k.machine)
            direct.run(10_000)
            val cells = macro.tapeCells()
            for (i in cells.indices) {
                assertEquals(direct.read((macro.leftEdge + i).toInt()), cells[i], "${k.name} block $block cell $i")
            }
            assertEquals(direct.ones(), cells.count { it == 1 }.toLong())
        }
    }

    @Test fun macroHistoryHasItsSize() {
        val img = macroHistory(BusyBeavers.bb5.machine, 3, rows = 40, columns = 90)
        assertEquals(90, img.width)
        assertEquals(40, img.height)
    }

    @Test fun zoomFillsItsFrameAtEveryScale() {
        // bb2 halts after 6 steps on a 4-cell span: close in, each cell is a 10-pixel block, and the
        // halted last row is four pale blocks with no head.
        val close = spaceTimeZoom(BusyBeavers.bb2.machine, 6, width = 40, height = 70)
        assertEquals(40, close.width)
        assertEquals(70, close.height)
        val last = (0 until 40).map { close.data[(69 * 40 + it) * 3] }
        assertTrue(last.all { it > 0.85f }, "last row $last")
        // Far out, ten million Antihydra steps still fit the same frame and the head is drawn.
        val far = spaceTimeZoom(BusyBeavers.antihydra.machine, 10_000_000, width = 60, height = 40)
        assertEquals(60, far.width)
        assertTrue((0 until 60 * 40).any { kotlin.math.abs(far.data[it * 3] - far.data[it * 3 + 1]) > 0.1f })
    }
}
