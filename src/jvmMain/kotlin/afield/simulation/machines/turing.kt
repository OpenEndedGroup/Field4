/**
 * Turing machines with two symbols and a handful of states, the machines of the busy beaver
 * problem: of all the n-state machines that halt when started on a blank tape, which runs longest?
 *
 * [TuringMachine.parse] reads the standard text notation used by bbchallenge.org, one
 * underscore-separated group per state, each group a pair of transitions for reading 0 and 1:
 * `1RB1LB_1LA1RZ` is the two-state champion. A transition is the symbol to write, the direction
 * (`L` or `R`) and the next state (`A`, `B`, ...; `Z` halts). `---` is a transition left
 * undefined, which also halts.
 *
 * [TuringRun] runs a machine one step at a time on an unbounded tape. [MacroRun] runs the same
 * machine on a tape of k-cell blocks held as run lengths, so it crosses a run of identical blocks
 * in one move; that is how the five-state champion reaches its halt after 47,176,870 steps in a
 * fraction of a second. [spaceTimeDiagram] and [spaceTimeHistory] draw the tape against time;
 * [spaceTimeZoom] draws any length of run into a fixed frame, for zooming out.
 *
 * The champions and holdouts in [BusyBeavers] are public facts; the framing follows Scott
 * Aaronson, "The Busy Beaver Frontier" (SIGACT News, 2020).
 */
package afield.simulation.machines

import afield.media.image.Img
import afield.media.image.upscaleNearest
import afield.simulation.agents.IntGrid
import afield.simulation.agents.toImg

/** The next-state code for the halting state `Z`. */
const val TM_HALT = -1

/** The next-state code for an undefined transition `---`, which halts like `Z`. */
const val TM_UNDEFINED = -2

/**
 * A Turing machine with [states] states over the symbols 0 and 1. Transition `i = state * 2 + read`
 * writes `write[i]`, moves right when `moveRight[i]` is true and enters state `next[i]`
 * ([TM_HALT] or [TM_UNDEFINED] to stop).
 */
class TuringMachine(val states: Int, val write: IntArray, val moveRight: BooleanArray, val next: IntArray) {
    init {
        require(states in 1..26) { "states must be 1..26, got $states" }
        require(write.size == states * 2 && moveRight.size == states * 2 && next.size == states * 2) {
            "transition arrays must have 2 * states = ${states * 2} entries"
        }
    }

    /** This machine in the standard text notation, the inverse of [parse]. */
    val notation: String
        get() = (0 until states).joinToString("_") { s -> transitionText(s, 0) + transitionText(s, 1) }

    /** One transition (`state`, `read`) in the standard notation, such as `1RB` or `---`. */
    fun transitionText(state: Int, read: Int): String {
        val i = state * 2 + read
        if (next[i] == TM_UNDEFINED) return "---"
        val target = if (next[i] == TM_HALT) 'Z' else 'A' + next[i]
        return "${write[i]}${if (moveRight[i]) 'R' else 'L'}$target"
    }

    /** A copy with the transition (`state`, `read`) replaced by [text], such as `1LC`. */
    fun withTransition(state: Int, read: Int, text: String): TuringMachine {
        val groups = (0 until states).map { s -> transitionText(s, 0) + transitionText(s, 1) }.toMutableList()
        val g = groups[state]
        groups[state] = if (read == 0) text + g.substring(3) else g.substring(0, 3) + text
        return parse(groups.joinToString("_"))
    }

    override fun toString(): String = notation

    companion object {
        /**
         * Parse the standard notation, such as `1RB1LC_1RC1RB_1RD0LE_1LA1LD_1RZ0LA`. A state letter past
         * the machine's last state (`Z`, or any other) halts.
         */
        fun parse(text: String): TuringMachine {
            val groups = text.trim().split('_')
            val n = groups.size
            val write = IntArray(n * 2)
            val move = BooleanArray(n * 2)
            val next = IntArray(n * 2)
            for ((s, g) in groups.withIndex()) {
                require(g.length == 6) { "state ${'A' + s} needs two 3-character transitions, got \"$g\"" }
                for (r in 0..1) {
                    val t = g.substring(r * 3, r * 3 + 3)
                    val i = s * 2 + r
                    if (t == "---") {
                        next[i] = TM_UNDEFINED
                        continue
                    }
                    require(t[0] == '0' || t[0] == '1') { "bad symbol '${t[0]}' in \"$t\"" }
                    require(t[1] == 'L' || t[1] == 'R') { "bad direction '${t[1]}' in \"$t\"" }
                    require(t[2] in 'A'..'Z') { "bad state '${t[2]}' in \"$t\"" }
                    write[i] = t[0] - '0'
                    move[i] = t[1] == 'R'
                    val target = t[2] - 'A'
                    next[i] = if (target >= n) TM_HALT else target
                }
            }
            return TuringMachine(n, write, move, next)
        }
    }
}

/** Parse the standard notation into a [TuringMachine]. */
fun turingMachine(text: String): TuringMachine = TuringMachine.parse(text)

/** A known machine: its [name], its [notation] and, when it halts, its [steps] and [ones]. */
data class KnownMachine(val name: String, val notation: String, val steps: Long?, val ones: Long?) {
    /** The parsed machine. */
    val machine: TuringMachine get() = TuringMachine.parse(notation)
}

/** The busy beaver champions for two to five states, and two machines nobody has settled. */
object BusyBeavers {
    /** BB(2) = 6 steps, 4 ones. */
    val bb2 = KnownMachine("BB(2)", "1RB1LB_1LA1RZ", 6, 4)

    /** BB(3) = 21 steps, 5 ones. */
    val bb3 = KnownMachine("BB(3)", "1RB1RZ_1LB0RC_1LC1LA", 21, 5)

    /** BB(4) = 107 steps, 13 ones (Brady, 1983). */
    val bb4 = KnownMachine("BB(4)", "1RB1LB_1LA0LC_1RZ1LD_1RD0RA", 107, 13)

    /** BB(5) = 47,176,870 steps, 4098 ones (Marxen and Buntrock, 1989; proved maximal in 2024). */
    val bb5 = KnownMachine("BB(5)", "1RB1LC_1RC1RB_1RD0LE_1LA1LD_1RZ0LA", 47_176_870, 4098)

    /**
     * Antihydra, a six-state machine whose halting is a Collatz-like question about iterating
     * `n -> floor(3n / 2) + 2`; nobody knows whether it halts.
     */
    val antihydra = KnownMachine("Antihydra", "1RB1RA_0LC1LE_1LD1LC_1LA0LB_1LF1RE_---0RA", null, null)

    /** The four champions, smallest first. */
    val champions: List<KnownMachine> get() = listOf(bb2, bb3, bb4, bb5)
}

/**
 * A machine running one step at a time on a blank, two-way unbounded tape. Positions are tape cells
 * relative to the start cell.
 */
class TuringRun(val machine: TuringMachine) {
    private var tape = ByteArray(1024)
    private var origin = 512

    /** The head's cell. */
    var head: Int = 0
        private set

    /** The current state, or [TM_HALT] / [TM_UNDEFINED] once stopped. */
    var state: Int = 0
        private set

    /** Steps taken, counting the halting transition. */
    var steps: Long = 0
        private set

    /** The leftmost and rightmost cells the head has visited. */
    var minHead: Int = 0
        private set
    var maxHead: Int = 0
        private set

    /** `true` once the machine has stopped. */
    val halted: Boolean get() = state < 0

    /** The symbol in [cell]. */
    fun read(cell: Int): Int {
        val i = cell + origin
        return if (i < 0 || i >= tape.size) 0 else tape[i].toInt()
    }

    /** How many 1s are on the tape. */
    fun ones(): Long = tape.count { it.toInt() == 1 }.toLong()

    /** Take one step; returns `false` when already halted. */
    fun step(): Boolean {
        if (halted) return false
        val i = head + origin
        val t = state * 2 + tape[i]
        tape[i] = machine.write[t].toByte()
        state = machine.next[t]
        head += if (machine.moveRight[t]) 1 else -1
        steps++
        if (head < minHead) minHead = head
        if (head > maxHead) maxHead = head
        ensure(head)
        return true
    }

    /** Run until halting or until [maxSteps] steps in total have been taken; returns [halted]. */
    fun run(maxSteps: Long): Boolean {
        val m = machine
        var tp = tape
        var h = head + origin
        var s = state
        var n = steps
        while (s >= 0 && n < maxSteps) {
            val t = s * 2 + tp[h]
            tp[h] = m.write[t].toByte()
            s = m.next[t]
            h += if (m.moveRight[t]) 1 else -1
            n++
            if (h <= 0 || h >= tp.size - 1) {
                head = h - origin; state = s; steps = n
                ensure(head)
                tp = tape; h = head + origin
            } else {
                val c = h - origin
                if (c < minHead) minHead = c
                if (c > maxHead) maxHead = c
            }
        }
        head = h - origin; state = s; steps = n
        if (head < minHead) minHead = head
        if (head > maxHead) maxHead = head
        return halted
    }

    private fun ensure(cell: Int) {
        val i = cell + origin
        if (i > 0 && i < tape.size - 1) return
        val grown = ByteArray(tape.size * 2)
        val shift = tape.size / 2
        System.arraycopy(tape, 0, grown, shift, tape.size)
        tape = grown
        origin += shift
    }
}

/** The outcome of running a machine: [halted], total [steps] and [ones] left on the tape. */
data class TuringResult(val halted: Boolean, val steps: Long, val ones: Long, val macroSteps: Long = steps)

/** Run [machine] step by step for at most [maxSteps] steps. */
fun runTuring(machine: TuringMachine, maxSteps: Long = 100_000_000): TuringResult {
    val run = TuringRun(machine)
    run.run(maxSteps)
    return TuringResult(run.halted, run.steps, run.ones())
}

/**
 * A machine run on a tape of [blockSize]-cell blocks stored as run lengths: a list of
 * `(block, count)` runs to the left of the head and another to the right. One macro step moves the
 * head into the next block and runs the machine there until it leaves the block. When it leaves
 * from the far side in the state it entered in, every block of the run would do the same, so the
 * whole run is rewritten at once and its steps are counted by multiplication.
 */
class MacroRun(val machine: TuringMachine, val blockSize: Int = 3) {
    init {
        require(blockSize in 1..20) { "blockSize must be 1..20, got $blockSize" }
    }

    private class Run(val block: Int, var count: Long)

    private val left = ArrayList<Run>()
    private val right = ArrayList<Run>()
    private var facingRight = true
    private val cache = HashMap<Int, LongArray>()

    /** The current state, or [TM_HALT] / [TM_UNDEFINED] once stopped. */
    var state: Int = 0
        private set

    /** Base-machine steps taken. */
    var steps: Long = 0
        private set

    /** Macro steps taken: one per block entered, or per run crossed in one move. */
    var macroSteps: Long = 0
        private set

    /** `true` if the run stopped because the machine cycles inside one block forever. */
    var loopsInBlock: Boolean = false
        private set

    /** `true` once the machine has stopped. */
    val halted: Boolean get() = state < 0

    /** How many runs the tape holds, a measure of how well it compresses. */
    val runCount: Int get() = left.size + right.size

    private var boundary = 0L

    /** The absolute cell (start cell = 0) of the leftmost stored cell, the first of [tapeCells]. */
    val leftEdge: Long get() = boundary - left.sumOf { it.count } * blockSize

    /**
     * The tape as cells, left to right, with blank blocks beyond the written runs omitted. Expands
     * every run, so it is only for drawing: the BB(5) champion's final tape is about 12,000 cells.
     */
    fun tapeCells(): IntArray {
        val runs = left + right.asReversed()
        val total = runs.sumOf { it.count } * blockSize
        val out = IntArray(total.toInt())
        var i = 0
        for (r in runs) repeat(r.count.toInt()) {
            for (b in blockSize - 1 downTo 0) out[i++] = (r.block shr b) and 1
        }
        return out
    }

    /** How many 1s are on the tape. */
    fun ones(): Long =
        (left + right).sumOf { Integer.bitCount(it.block).toLong() * it.count }

    private fun push(side: ArrayList<Run>, block: Int, count: Long) {
        val last = side.lastOrNull()
        if (last != null && last.block == block) last.count += count else side.add(Run(block, count))
    }

    /**
     * Enter a block in [state] from the left (`fromLeft`) and run until the head leaves it. Returns
     * `[newBlock, newState, exitsRight (1/0), steps]`, or steps = -1 for a loop inside the block.
     */
    private fun transition(state: Int, block: Int, fromLeft: Boolean): LongArray {
        val key = (state * 2 + (if (fromLeft) 1 else 0)) shl blockSize or block
        cache[key]?.let { return it }
        var b = block
        var s = state
        var pos = if (fromLeft) 0 else blockSize - 1
        var n = 0L
        val limit = machine.states.toLong() * blockSize * (1L shl blockSize) + 1
        while (true) {
            val bit = blockSize - 1 - pos
            val t = s * 2 + ((b shr bit) and 1)
            b = if (machine.write[t] == 1) b or (1 shl bit) else b and (1 shl bit).inv()
            s = machine.next[t]
            pos += if (machine.moveRight[t]) 1 else -1
            n++
            if (s < 0 || pos < 0 || pos >= blockSize) break
            if (n > limit) { n = -1; break }
        }
        val out = longArrayOf(b.toLong(), s.toLong(), if (pos >= blockSize) 1 else 0, n)
        cache[key] = out
        return out
    }

    /** Run until halting or until [maxSteps] base steps; returns [halted]. */
    fun run(maxSteps: Long = Long.MAX_VALUE): Boolean {
        while (!halted && !loopsInBlock && steps < maxSteps) macroStep()
        return halted
    }

    /** Take one macro step. */
    fun macroStep() {
        if (halted || loopsInBlock) return
        val ahead = if (facingRight) right else left
        val behind = if (facingRight) left else right
        val runAhead = ahead.lastOrNull()
        val block = runAhead?.block ?: 0
        val tr = transition(state, block, facingRight)
        if (tr[3] < 0) { loopsInBlock = true; return }
        val newBlock = tr[0].toInt()
        val newState = tr[1].toInt()
        val exitsForward = (tr[2] == 1L) == facingRight
        macroSteps++
        if (newState >= 0 && newState == state && exitsForward && runAhead != null) {
            // Every block of this run behaves alike: cross it in one move.
            ahead.removeAt(ahead.size - 1)
            steps += tr[3] * runAhead.count
            boundary += if (facingRight) blockSize * runAhead.count else -blockSize * runAhead.count
            push(behind, newBlock, runAhead.count)
            return
        }
        if (runAhead != null) {
            if (--runAhead.count == 0L) ahead.removeAt(ahead.size - 1)
        }
        steps += tr[3]
        state = newState
        if (newState < 0) {
            push(ahead, newBlock, 1)
            return
        }
        if (exitsForward) {
            boundary += if (facingRight) blockSize else -blockSize
            push(behind, newBlock, 1)
        } else {
            push(ahead, newBlock, 1)
            facingRight = !facingRight
        }
    }
}

/** Run [machine] on a run-length macro tape of [blockSize]-cell blocks for at most [maxSteps] steps. */
fun runTuringAccelerated(machine: TuringMachine, blockSize: Int = 3, maxSteps: Long = Long.MAX_VALUE): TuringResult {
    val run = MacroRun(machine, blockSize)
    run.run(maxSteps)
    return TuringResult(run.halted, run.steps, run.ones(), run.macroSteps)
}

/**
 * The space-time diagram of the first [steps] steps: one row per moment, time downward, one column
 * per tape cell over the cells the head visits. A cell holds its symbol (0 or 1); the head's cell
 * holds `2 + state`, so [turingPalette] can colour it by state.
 */
fun spaceTimeDiagram(machine: TuringMachine, steps: Int, margin: Int = 1): IntGrid {
    require(steps >= 0) { "steps must be >= 0" }
    val probe = TuringRun(machine)
    probe.run(steps.toLong())
    val lo = probe.minHead - margin
    val width = probe.maxHead - lo + 1 + margin
    val rows = probe.steps.toInt() + 1
    val cells = IntArray(width * rows)
    val run = TuringRun(machine)
    for (r in 0 until rows) {
        for (x in 0 until width) cells[r * width + x] = run.read(x + lo)
        val hx = run.head - lo
        if (!run.halted && hx in 0 until width) cells[r * width + hx] = 2 + run.state
        run.step()
    }
    return IntGrid(width, rows, cells, wrap = false)
}

/** Colours for a [spaceTimeDiagram]: dark blank cells, pale 1s, then one hue per state for the head. */
fun turingPalette(states: Int): List<Triple<Float, Float, Float>> {
    val heads = listOf(
        Triple(0.95f, 0.35f, 0.25f), Triple(0.25f, 0.65f, 0.95f), Triple(0.35f, 0.85f, 0.40f),
        Triple(0.95f, 0.75f, 0.20f), Triple(0.75f, 0.40f, 0.95f), Triple(0.20f, 0.85f, 0.85f),
    )
    return listOf(Triple(0.07f, 0.08f, 0.10f), Triple(0.86f, 0.86f, 0.82f)) +
        (0 until states).map { heads[it % heads.size] }
}

/** A [spaceTimeDiagram] drawn through [turingPalette], each cell [cellPixels] pixels square. */
fun TuringMachine.spaceTimeImg(steps: Int, cellPixels: Int = 4): Img {
    val img = spaceTimeDiagram(this, steps).toImg(turingPalette(states))
    return if (cellPixels > 1) img.upscaleNearest(cellPixels) else img
}

/**
 * A long run's whole history squeezed into a [columns] by [rows] picture. Row `r` is the tape after
 * `r * steps / (rows - 1)` steps; each pixel's brightness is the fraction of 1s in the cells it
 * covers, and the head's pixel is drawn in its state's colour. The tape span is measured by a first
 * run, so the picture always covers every cell the head reaches.
 */
class TuringHistory(val machine: TuringMachine, val steps: Long, val rows: Int, val columns: Int) {
    /** The leftmost and rightmost cells visited. */
    val minCell: Int
    val maxCell: Int

    /** The head's cell at each row. */
    val headCells = IntArray(rows)

    /** The state at each row, or a negative code once halted. */
    val headStates = IntArray(rows)

    /** The number of 1s at each row. */
    val onesAt = LongArray(rows)

    /** Steps actually taken (fewer than [steps] when the machine halts first). */
    val stepsTaken: Long

    /** The picture, RGB. */
    val img: Img

    init {
        require(rows >= 2 && columns >= 1) { "need rows >= 2 and columns >= 1" }
        val probe = TuringRun(machine)
        probe.run(steps)
        stepsTaken = probe.steps
        minCell = probe.minHead
        maxCell = probe.maxHead
        val span = (maxCell - minCell + 1).toDouble()
        val palette = turingPalette(machine.states)
        val out = FloatArray(columns * rows * 3)
        val run = TuringRun(machine)
        val sums = IntArray(columns)
        val counts = IntArray(columns)
        for (c in 0 until (maxCell - minCell + 1)) counts[(c * columns / span).toInt().coerceAtMost(columns - 1)]++
        var ones = 0L
        for (r in 0 until rows) {
            run.run(stepsTaken * r / (rows - 1))
            sums.fill(0)
            ones = 0
            for (c in 0 until (maxCell - minCell + 1)) {
                if (run.read(c + minCell) == 1) {
                    sums[(c * columns / span).toInt().coerceAtMost(columns - 1)]++
                    ones++
                }
            }
            onesAt[r] = ones
            headCells[r] = run.head
            headStates[r] = run.state
            for (x in 0 until columns) {
                val v = if (counts[x] == 0) 0f else 0.07f + 0.83f * sums[x] / counts[x]
                val o = (r * columns + x) * 3
                out[o] = v; out[o + 1] = v; out[o + 2] = v * 0.95f
            }
            if (run.state >= 0) {
                val hx = ((run.head - minCell) * columns / span).toInt().coerceIn(0, columns - 1)
                val c = palette[2 + run.state]
                val o = (r * columns + hx) * 3
                out[o] = c.first; out[o + 1] = c.second; out[o + 2] = c.third
            }
        }
        img = Img(columns, rows, 3, out)
    }
}

/** The whole of a long run as one picture; see [TuringHistory]. */
fun spaceTimeHistory(machine: TuringMachine, steps: Long, rows: Int = 600, columns: Int = 800): TuringHistory =
    TuringHistory(machine, steps, rows, columns)

/**
 * The first [steps] steps of [machine] drawn into exactly [width] by [height] pixels, at whatever
 * scale that takes, so a sequence of growing [steps] is a continuous zoom out of one run.
 *
 * Time runs down: row `y` is the tape after `y * steps / (height - 1)` steps. Across, the picture
 * spans every cell the head visits in those steps, or [minCells] cells centred on them when that is
 * wider, so a zoom can keep its cells near square while the run is still narrow. When a pixel covers less than a cell (close in)
 * each cell is a crisp block of whole pixels, never blended; when it covers several (far out) its
 * brightness is their fraction of 1s, as in [TuringHistory]. Rows repeat a step when there are more
 * rows than steps.
 *
 * The head is drawn in its state's [turingPalette] colour over the cells it sits on, but never smaller
 * than [headSide] pixels square, so the head's path stays visible as the run shrinks to a few pixels
 * per thousand steps.
 *
 * ```
 * val hydra = BusyBeavers.antihydra.machine
 * showImg(spaceTimeZoom(hydra, 300, 720, 720))          // single cells
 * showImg(spaceTimeZoom(hydra, 10_000_000, 720, 720))   // the whole first ten million steps
 * ```
 */
fun spaceTimeZoom(machine: TuringMachine, steps: Long, width: Int, height: Int, headSide: Int = 3, minCells: Long = 0): Img {
    require(width >= 1 && height >= 2) { "need width >= 1 and height >= 2" }
    require(steps >= 1) { "steps must be >= 1" }
    val probe = TuringRun(machine)
    probe.run(steps)
    val taken = probe.steps
    val visited = (probe.maxHead - probe.minHead + 1).toLong()
    val span = maxOf(visited, minCells)
    val lo = probe.minHead - ((span - visited) / 2).toInt()
    val palette = turingPalette(machine.states)
    val out = FloatArray(width * height * 3)
    // Pixel column x covers cells [first[x], first[x + 1]), at least one cell wide.
    val first = IntArray(width + 1) { (it * span / width).toInt() }
    val run = TuringRun(machine)
    val heads = IntArray(height)
    val states = IntArray(height)
    for (y in 0 until height) {
        run.run(taken * y / (height - 1))
        for (x in 0 until width) {
            val a = first[x]
            val b = maxOf(a + 1, first[x + 1])
            var ones = 0
            for (c in a until b) ones += run.read(c + lo)
            val v = 0.07f + 0.83f * ones / (b - a)
            val o = (y * width + x) * 3
            out[o] = v; out[o + 1] = v; out[o + 2] = v * 0.95f
        }
        heads[y] = run.head - lo
        states[y] = run.state
    }
    for (y in 0 until height) {
        if (states[y] < 0) continue
        val c = palette[2 + states[y]]
        // The pixels of the head's cell, widened about their centre to headSide.
        var x0 = ((heads[y].toLong() * width + span - 1) / span).toInt()
        var x1 = maxOf(x0 + 1, (((heads[y] + 1L) * width + span - 1) / span).toInt())
        if (x1 - x0 < headSide) {
            val mid = (x0 + x1) / 2
            x0 = mid - headSide / 2
            x1 = x0 + headSide
        }
        // Rows that already repeat this step need no vertical widening.
        val rowsPerStep = height.toDouble() / taken
        val tall = if (rowsPerStep >= headSide) 1 else headSide
        for (yy in (y - tall / 2) until (y - tall / 2 + tall)) {
            if (yy !in 0 until height) continue
            for (xx in x0.coerceAtLeast(0) until x1.coerceAtMost(width)) {
                val o = (yy * width + xx) * 3
                out[o] = c.first; out[o + 1] = c.second; out[o + 2] = c.third
            }
        }
    }
    return Img(width, height, 3, out)
}

/**
 * The [MacroRun] of [machine] drawn in macro time: row `r` is the tape after
 * `r * moves / (rows - 1)` macro moves, where `moves` is how many the run takes to halt (or
 * [maxMoves]). A long sweep over a run of identical blocks takes one move, so each sweep shrinks to
 * a single row and the history's repeating structure shows at every scale. Tape cells are binned into [columns] as in
 * [TuringHistory], aligned to the cells the run ever writes.
 */
fun macroHistory(machine: TuringMachine, blockSize: Int = 3, rows: Int = 600, columns: Int = 800, maxMoves: Long = 10_000_000): Img {
    require(rows >= 2 && columns >= 1) { "need rows >= 2 and columns >= 1" }
    val probe = MacroRun(machine, blockSize)
    while (!probe.halted && !probe.loopsInBlock && probe.macroSteps < maxMoves) probe.macroStep()
    val moves = probe.macroSteps
    // Record each sampled row's tape, and its left edge in absolute cells (start cell = 0).
    val tapes = ArrayList<IntArray>()
    val lefts = LongArray(rows)
    val run = MacroRun(machine, blockSize)
    var lo = 0L
    var hi = 0L
    for (r in 0 until rows) {
        val target = moves * r / (rows - 1)
        while (run.macroSteps < target && !run.halted && !run.loopsInBlock) run.macroStep()
        val cells = run.tapeCells()
        tapes.add(cells)
        lefts[r] = run.leftEdge
        lo = minOf(lo, run.leftEdge)
        hi = maxOf(hi, run.leftEdge + cells.size)
    }
    val span = (hi - lo).coerceAtLeast(1).toDouble()
    val out = FloatArray(columns * rows * 3)
    val sums = IntArray(columns)
    val counts = IntArray(columns)
    for (c in 0 until (hi - lo).toInt()) counts[(c * columns / span).toInt().coerceAtMost(columns - 1)]++
    for (r in 0 until rows) {
        sums.fill(0)
        val cells = tapes[r]
        val off = lefts[r] - lo
        for (i in cells.indices) if (cells[i] == 1) sums[((off + i) * columns / span).toInt().coerceAtMost(columns - 1)]++
        for (x in 0 until columns) {
            val v = if (counts[x] == 0) 0f else 0.07f + 0.83f * sums[x] / counts[x]
            val o = (r * columns + x) * 3
            out[o] = v; out[o + 1] = v; out[o + 2] = v * 0.95f
        }
    }
    return Img(columns, rows, 3, out)
}
