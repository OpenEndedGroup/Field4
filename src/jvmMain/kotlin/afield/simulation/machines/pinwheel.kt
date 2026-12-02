/**
 * A register model of a pinwheel calculator, the hand-cranked desk machine of the Odhner family.
 *
 * Each input disk carries nine pins, of which as many are pushed out as the digit set on it. One
 * turn of the crank carries every extended pin past an intermediate gear that steps the matching
 * accumulator digit by one; turning the crank backwards steps it down. When an accumulator digit
 * rolls over, a cam pushes a wedge into the path of the next column's carry pin, and the carry pins
 * pass the gears in a staggered order, lowest column first, so one carry can trigger the next
 * within the same turn. The crank counter counts turns at the carriage position, so multiplying is
 * cranking and shifting, and dividing is subtracting until the accumulator underflows.
 *
 * [PinwheelCalculator] holds the state and steps through a turn one event at a time, so a drawing
 * ([pinwheelDrawing]) can show any moment of it. The description follows lcamtuf's
 * "How did pinwheel calculators work?" (blog.coredump.cx, 2026).
 */
package afield.simulation.machines

/** What happened at one moment of a crank turn, as reported by [PinwheelCalculator.step]. */
enum class PinwheelEventKind {
    /** An extended pin on an input disk stepped its accumulator digit. */
    PIN,

    /** A deflected carry pin stepped the next accumulator digit. */
    CARRY,

    /** The turn finished and the crank counter moved. */
    COUNTER,
}

/**
 * One event of a crank turn: the crank [angle] in degrees at which it happens, its [kind], and the
 * accumulator [column] it moves (the counter column for [PinwheelEventKind.COUNTER]).
 */
data class PinwheelEvent(val angle: Double, val kind: PinwheelEventKind, val column: Int)

/**
 * A pinwheel calculator with [inputDigits] input disks, an accumulator of [accumulatorDigits]
 * digits and a crank counter of [counterDigits] digits. Digit arrays are least significant first.
 *
 * Use [setInput], then [crank] (whole turns) or [beginTurn] and [step] (one event at a time),
 * [shiftCarriage], and the [multiply] / [divide] procedures that do what an operator would.
 */
class PinwheelCalculator(val inputDigits: Int = 4, val accumulatorDigits: Int = 6, val counterDigits: Int = 4) {
    /** The digit set on each input disk, which is also how many of its nine pins are extended. */
    val input = IntArray(inputDigits)

    /** The accumulator (result) digits. */
    val accumulator = IntArray(accumulatorDigits)

    /** The crank counter digits; [counterNegative] says whether they count subtracting turns. */
    val counter = IntArray(counterDigits)

    /** True while the counter holds a count of backward turns, which the machine shows in red. */
    var counterNegative = false
        private set

    /** How many columns the accumulator carriage is shifted: input disk i drives accumulator column i + carriage. */
    var carriage = 0
        private set

    /** Which accumulator columns have their carry wedge pushed into the carry pin's path. */
    val carryArmed = BooleanArray(accumulatorDigits)

    /** Crank angle within the current turn, in degrees from 0 to 360. */
    var angle = 0.0
        private set

    /** +1 while a forward (adding) turn is in progress, -1 for a backward turn, 0 between turns. */
    var direction = 0
        private set

    /** Rings when a carry or borrow runs off the top of the accumulator; cleared by [clearBell]. */
    var bell = false
        private set

    private var nextEvent = 0

    /**
     * The crank angle at which each accumulator column last moved in the current turn (NaN if it
     * has not), so a drawing can light a gear for a moment after it turns.
     */
    val movedAt = DoubleArray(accumulatorDigits) { Double.NaN }

    /** The crank angle at which each column's carry pin last fired in the current turn (NaN if it has not). */
    val carriedAt = DoubleArray(accumulatorDigits) { Double.NaN }

    /** The crank angle at which the counter last moved in the current turn (NaN if it has not). */
    var countedAt = Double.NaN
        private set

    /** Every event of one turn, in crank-angle order: pins, then staggered carries, then the counter. */
    val events: List<PinwheelEvent> =
        (0 until 9).map { PinwheelEvent(PIN_START + it * PIN_SPACING, PinwheelEventKind.PIN, it) } +
            (1 until accumulatorDigits).map {
                PinwheelEvent(CARRY_START + (it - 1) * CARRY_SPACING, PinwheelEventKind.CARRY, it)
            } +
            PinwheelEvent(COUNTER_ANGLE, PinwheelEventKind.COUNTER, 0)

    /** The input register as a number. */
    val inputValue: Long get() = valueOf(input)

    /** The accumulator as a number. */
    val accumulatorValue: Long get() = valueOf(accumulator)

    /** The crank counter as a signed number of turns (negative for backward turns). */
    val counterValue: Long get() = if (counterNegative) -valueOf(counter) else valueOf(counter)

    /** Sets the input disks to [value], moving each disk's setting lever. */
    fun setInput(value: Long) = fill(input, value, "input")

    /** Loads [value] straight into the accumulator, as an operator does by cranking it in before dividing. */
    fun setAccumulator(value: Long) = fill(accumulator, value, "accumulator")

    /** Zeroes the accumulator and counter, like the two clearing wings, and puts the carriage home. */
    fun clear() {
        accumulator.fill(0)
        counter.fill(0)
        counterNegative = false
        carryArmed.fill(false)
        carriage = 0
        bell = false
    }

    /** Silences the bell after an overflow or underflow. */
    fun clearBell() {
        bell = false
    }

    /** Shifts the carriage by [by] columns (positive moves it so the input works on higher accumulator columns). */
    fun shiftCarriage(by: Int) {
        check(direction == 0) { "shift the carriage between turns, not during one" }
        val to = carriage + by
        require(to in 0..(accumulatorDigits - inputDigits)) { "carriage can shift between 0 and ${accumulatorDigits - inputDigits}" }
        carriage = to
    }

    /** Starts a turn: [forward] true adds the input, false subtracts it. */
    fun beginTurn(forward: Boolean = true) {
        check(direction == 0) { "a turn is already in progress" }
        direction = if (forward) 1 else -1
        angle = 0.0
        nextEvent = 0
        movedAt.fill(Double.NaN)
        carriedAt.fill(Double.NaN)
        countedAt = Double.NaN
    }

    /** True while a turn is in progress. */
    val turning: Boolean get() = direction != 0

    /**
     * Moves the crank to the next event of the current turn that does something and applies it.
     * Pins that are retracted and carry pins that are not deflected pass without effect and are
     * skipped. Returns the event, or null once the turn has finished.
     */
    fun step(): PinwheelEvent? {
        check(direction != 0) { "begin a turn first" }
        while (nextEvent < events.size) {
            val e = events[nextEvent++]
            angle = e.angle
            if (apply(e)) return e
        }
        angle = 360.0
        direction = 0
        return null
    }

    /**
     * Turns the crank on to [to] degrees, applying every event up to it. Lets a slider scrub through
     * a turn; the turn ends when [to] reaches 360.
     */
    fun advanceTo(to: Double) {
        check(direction != 0) { "begin a turn first" }
        while (nextEvent < events.size && events[nextEvent].angle <= to) {
            val e = events[nextEvent++]
            apply(e)
        }
        angle = to.coerceAtMost(360.0)
        if (to >= 360.0) {
            nextEvent = events.size
            direction = 0
        }
    }

    /** Turns the crank [turns] whole times, forwards (adding) or backwards (subtracting). */
    fun crank(turns: Int = 1, forward: Boolean = true) {
        repeat(turns) {
            beginTurn(forward)
            while (step() != null) Unit
        }
    }

    /**
     * Multiplies the input by [multiplier] the way an operator does: for each multiplier digit,
     * lowest first, crank that many turns, then shift the carriage one column. Leaves the carriage
     * where it ended.
     */
    fun multiply(multiplier: Long) {
        var m = multiplier
        var first = true
        while (m > 0) {
            if (!first) shiftCarriage(1)
            crank((m % 10).toInt())
            m /= 10
            first = false
        }
    }

    /**
     * Divides the accumulator by the input by repeated subtraction: shift the carriage as far as it
     * goes, subtract until the bell rings, add one turn back, shift down a column and repeat. The
     * quotient is left in the counter (as backward turns) and the remainder in the accumulator.
     */
    fun divide() {
        require(inputValue > 0) { "divide by a non-zero input" }
        shiftCarriage(accumulatorDigits - inputDigits - carriage)
        while (true) {
            while (true) {
                crank(1, forward = false)
                if (bell) {
                    clearBell()
                    crank(1, forward = true)
                    clearBell()
                    break
                }
            }
            if (carriage == 0) break
            shiftCarriage(-1)
        }
    }

    private fun apply(e: PinwheelEvent): Boolean = when (e.kind) {
        PinwheelEventKind.PIN -> {
            var any = false
            for (disk in 0 until inputDigits) {
                if (input[disk] > e.column) {
                    movedAt[disk + carriage] = e.angle
                    stepAccumulator(disk + carriage)
                    any = true
                }
            }
            any
        }
        PinwheelEventKind.CARRY ->
            if (carryArmed[e.column]) {
                carryArmed[e.column] = false
                movedAt[e.column] = e.angle
                carriedAt[e.column] = e.angle
                stepAccumulator(e.column)
                true
            } else {
                false
            }
        PinwheelEventKind.COUNTER -> {
            countedAt = e.angle
            stepCounter()
            true
        }
    }

    private fun stepAccumulator(column: Int) {
        val d = accumulator[column] + direction
        accumulator[column] = Math.floorMod(d, 10)
        if (d !in 0..9) {
            if (column + 1 < accumulatorDigits) carryArmed[column + 1] = true else bell = true
        }
    }

    private fun stepCounter() {
        // The counter counts turns away from zero in one sense; a turn the other way first counts back down.
        val sign = if (valueOf(counter) == 0L) direction else if (counterNegative) -1 else 1
        if (valueOf(counter) == 0L) counterNegative = direction < 0
        val delta = direction * sign
        var c = carriage
        var carry = delta
        while (carry != 0 && c < counterDigits) {
            val d = counter[c] + carry
            counter[c] = Math.floorMod(d, 10)
            carry = if (d > 9) 1 else if (d < 0) -1 else 0
            c++
        }
        if (valueOf(counter) == 0L) counterNegative = false
    }

    private fun fill(into: IntArray, value: Long, what: String) {
        require(value >= 0) { "$what holds non-negative numbers" }
        var v = value
        for (i in into.indices) {
            into[i] = (v % 10).toInt()
            v /= 10
        }
        require(v == 0L) { "$value does not fit in ${into.size} $what digits" }
    }

    // Angles at which events happen in a turn; the drawing places pins and carry pins from these.
    companion object {
        /** Crank angle at which the first pin meets its intermediate gear. */
        const val PIN_START = 20.0

        /** Degrees between neighbouring pins. */
        const val PIN_SPACING = 16.0

        /** Crank angle at which the column-1 carry pin passes; higher columns follow. */
        const val CARRY_START = 190.0

        /** Degrees between the staggered carry pins of neighbouring columns. */
        const val CARRY_SPACING = 22.0

        /** Crank angle at which the counter moves. */
        const val COUNTER_ANGLE = 340.0

        private fun valueOf(digits: IntArray): Long = digits.foldRight(0L) { d, acc -> acc * 10 + d }
    }
}
