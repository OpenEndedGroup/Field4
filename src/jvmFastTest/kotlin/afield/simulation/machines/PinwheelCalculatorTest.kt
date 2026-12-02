package afield.simulation.machines

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PinwheelCalculatorTest {
    @Test fun aDigitExtendsThatManyPins() {
        val c = PinwheelCalculator()
        c.setInput(3)
        c.beginTurn()
        var pins = 0
        while (true) {
            val e = c.step() ?: break
            if (e.kind == PinwheelEventKind.PIN) pins++
        }
        assertEquals(3, pins)
        assertEquals(3L, c.accumulatorValue)
        assertEquals(1L, c.counterValue)
    }

    @Test fun twoCranksAddTwoNumbers() {
        val c = PinwheelCalculator()
        c.setInput(1234)
        c.crank()
        c.setInput(4321)
        c.crank()
        assertEquals(5555L, c.accumulatorValue)
        assertEquals(2L, c.counterValue)
    }

    @Test fun nineNineNineNinePlusOneRipplesLowestColumnFirst() {
        val c = PinwheelCalculator()
        c.setAccumulator(9999)
        c.setInput(1)
        c.beginTurn()
        val carries = ArrayList<Int>()
        while (true) {
            val e = c.step() ?: break
            if (e.kind == PinwheelEventKind.CARRY) carries += e.column
        }
        assertEquals([1, 2, 3, 4], carries)
        assertEquals(10000L, c.accumulatorValue)
        assertFalse(c.carryArmed.any { it })
    }

    @Test fun reverseCrankSubtractsAndCountsInRed() {
        val c = PinwheelCalculator()
        c.setAccumulator(1000)
        c.setInput(1)
        c.crank(forward = false)
        assertEquals(999L, c.accumulatorValue)
        assertEquals(-1L, c.counterValue)
        assertFalse(c.bell)
    }

    @Test fun underflowRingsTheBell() {
        val c = PinwheelCalculator()
        c.setInput(1)
        c.crank(forward = false)
        assertTrue(c.bell)
        assertEquals(999999L, c.accumulatorValue)
    }

    @Test fun multiplyByCrankingAndShifting() {
        val c = PinwheelCalculator()
        c.setInput(79)
        c.multiply(123)
        assertEquals(9717L, c.accumulatorValue)
        assertEquals(123L, c.counterValue)
        assertEquals(2, c.carriage)
    }

    @Test fun divideByRepeatedSubtraction() {
        val c = PinwheelCalculator()
        c.setAccumulator(9717 + 50)
        c.setInput(79)
        c.divide()
        assertEquals(123L, -c.counterValue)
        assertEquals(50L, c.accumulatorValue)
        assertEquals(0, c.carriage)
    }

    @Test fun scrubbingMatchesStepping() {
        val a = PinwheelCalculator().apply { setAccumulator(9999); setInput(1) }
        a.beginTurn()
        a.advanceTo(200.0)
        // The pin has made 9990 and the column-1 carry pin has passed: 9900, with column 2 armed.
        assertEquals(9900L, a.accumulatorValue)
        assertTrue(a.carryArmed[2])
        a.advanceTo(360.0)
        assertEquals(10000L, a.accumulatorValue)
        assertFalse(a.turning)
    }

    @Test fun recordsWhenEachColumnMovedThisTurn() {
        val c = PinwheelCalculator().apply { setAccumulator(9999); setInput(1) }
        c.crank()
        assertEquals(PinwheelCalculator.PIN_START, c.movedAt[0])
        assertEquals(PinwheelCalculator.CARRY_START + 3 * PinwheelCalculator.CARRY_SPACING, c.carriedAt[4])
        assertEquals(PinwheelCalculator.COUNTER_ANGLE, c.countedAt)
        c.beginTurn()
        assertTrue(c.movedAt[0].isNaN())
    }

    @Test fun drawingIsNotEmpty() {
        val c = PinwheelCalculator()
        c.setInput(3)
        assertTrue(pinwheelDrawing(c).size > 50)
    }
}
