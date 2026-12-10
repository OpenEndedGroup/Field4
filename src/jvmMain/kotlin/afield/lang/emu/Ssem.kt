@file:afield.runtime.completion.CompletionCategory("Simulation")

package afield.lang.emu

import afield.geometry.path.FLine
import afield.graphics.render.color
import afield.graphics.render.filled
import afield.graphics.render.stroked
import afield.graphics.render.thickness
import afield.math.linalg.vec

/**
 * The Manchester Baby (the Small-Scale Experimental Machine of 1948) as a Field-native core: an
 * assembler for its seven instructions, a machine you step from a box, and its 32×32 store drawn
 * as FLines the way the Williams-tube CRT showed it.
 *
 * This began as a plan to host emuStudio's SSEM plugins in-process. emuStudio (GPL-3.0) publishes
 * only its plugin API, `net.emustudio:emulib`, to Maven Central; the CPU, memory and assembler
 * plugins ship only inside the release zip and are started through its application context, so
 * hosting them would mean vendoring jars the build cannot pin. The Baby is small enough to write
 * from the 1948 instruction set instead, and nothing here is copied from emuStudio.
 *
 * ```kotlin
 * val baby = SsemMachine(Ssem.assemble("""
 *     01 LDN 20   ; A = -store[20]
 *     02 STO 21
 *     03 LDN 21   ; A = store[20]
 *     04 SUB 22   ; A = A - 1
 *     05 STO 20
 *     06 CMP      ; skip next if A < 0
 *     07 JMP 23   ; back to line 1 (store[23] holds 0, CI is incremented first)
 *     08 STP
 *     20 NUM 5
 *     22 NUM 1
 *     23 NUM 0
 * """))
 * baby.run()
 * lines(baby.crt())
 * ```
 *
 * Word layout follows the original: bits 0–4 of an instruction are the store line, bits 13–15
 * the function. Bit 0 is the least significant and is drawn at the left, as on the CRT.
 */
object Ssem {
    /** Function numbers (bits 13–15 of an instruction word). */
    val functions = mapOf(
        "JMP" to 0, "JRP" to 1, "JPR" to 1, "LDN" to 2, "STO" to 3,
        "SUB" to 4, "CMP" to 6, "SKN" to 6, "STP" to 7, "HLT" to 7,
    )

    /**
     * Assembles [source] into a 32-word store. Each line is `[line] MNEMONIC [operand]`; an omitted
     * line number means the line after the previous one. `NUM n` stores a signed number and
     * `BNUM bits` a binary one written least significant bit first, as on the CRT. Text after `;`
     * or `//` is a comment. Throws [IllegalArgumentException] naming the offending source line.
     */
    fun assemble(source: String): IntArray {
        val store = IntArray(32)
        var next = 0
        source.lines().forEachIndexed { i, raw ->
            val text = raw.substringBefore(";").substringBefore("//").trim()
            if (text.isEmpty()) return@forEachIndexed
            val tokens = text.split(Regex("\\s+")).toMutableList()
            fun fail(why: String): Nothing = throw IllegalArgumentException("line ${i + 1} '$raw': $why")
            val at = tokens.first().toIntOrNull()?.also { tokens.removeAt(0) } ?: next
            if (at !in 0..31) fail("store line $at is outside 0..31")
            if (tokens.isEmpty()) fail("missing instruction")
            val op = tokens[0].uppercase()
            val arg = tokens.getOrNull(1)
            store[at] = when (op) {
                "NUM" -> arg?.toLongOrNull()?.toInt() ?: fail("NUM needs a number")
                "BNUM" -> {
                    val bits = arg ?: fail("BNUM needs binary digits")
                    if (bits.length > 32 || bits.any { it != '0' && it != '1' }) fail("BNUM takes up to 32 binary digits")
                    bits.foldIndexed(0) { b, acc, c -> if (c == '1') acc or (1 shl b) else acc }
                }
                else -> {
                    val f = functions[op] ?: fail("unknown instruction $op")
                    val line = if (f == 6 || f == 7) 0 else arg?.toIntOrNull() ?: fail("$op needs a store line")
                    if (line !in 0..31) fail("operand $line is outside 0..31")
                    line or (f shl 13)
                }
            }
            next = at + 1
        }
        return store
    }

    /** Reads one instruction word back as assembly, for listings and traces. */
    fun disassemble(word: Int): String {
        val f = (word ushr 13) and 7
        val line = word and 31
        return when (f) {
            0 -> "JMP $line"; 1 -> "JRP $line"; 2 -> "LDN $line"; 3 -> "STO $line"
            4, 5 -> "SUB $line"; 6 -> "CMP"; else -> "STP"
        }
    }
}

/** One store write made by [SsemMachine.step]: which step, from which instruction line, to which line, and the value. */
data class SsemWrite(val step: Long, val fromLine: Int, val line: Int, val old: Int, val value: Int)

/**
 * A running Manchester Baby: 32 words of store, the accumulator [a] and the control instruction
 * [ci]. As in 1948, [ci] is incremented *before* each fetch, so a program loaded at line 1 starts
 * with `ci = 0`, and a jump to the address held in a store line lands one after it.
 *
 * Every [step] records its store write in [writes], so you can ask where a value came from with
 * [lastWriteTo].
 */
class SsemMachine(program: IntArray = IntArray(32)) {
    /** The store, 32 words; edit it freely between steps. */
    val store: IntArray = program.copyOf(32)
    /** The accumulator. */
    var a = 0
    /** The control instruction (program counter), incremented before each fetch. */
    var ci = 0
    /** True once an `STP` has run. */
    var stopped = false
        private set
    /** Instructions executed so far. */
    var steps = 0L
        private set
    /** Every store write, oldest first. */
    val writes = mutableListOf<SsemWrite>()

    /** Runs one instruction; returns false (and does nothing) once stopped. */
    fun step(): Boolean {
        if (stopped) return false
        ci = (ci + 1) and 31
        val word = store[ci]
        val line = word and 31
        when ((word ushr 13) and 7) {
            0 -> ci = store[line] and 31
            1 -> ci = (ci + store[line]) and 31
            2 -> a = -store[line]
            3 -> {
                writes += SsemWrite(steps, ci, line, store[line], a)
                store[line] = a
            }
            4, 5 -> a -= store[line]
            6 -> if (a < 0) ci = (ci + 1) and 31
            7 -> stopped = true
        }
        steps++
        return !stopped
    }

    /** Steps until `STP` or [maxSteps]; returns the number of steps taken. */
    fun run(maxSteps: Int = 100_000): Int {
        if (stopped) return 0
        var n = 0
        while (n < maxSteps && step()) n++
        return if (stopped) n + 1 else n
    }

    /** The most recent write to store [line], or null if the program never wrote it. */
    fun lastWriteTo(line: Int): SsemWrite? = writes.lastOrNull { it.line == line }

    /** The store as text, one line per word: line number, bits (LSB first) and disassembly. */
    fun listing(): String = store.indices.joinToString("\n") { i ->
        val bits = (0 until 32).joinToString("") { if ((store[i] ushr it) and 1 == 1) "1" else "0" }
        val mark = if (i == ci) ">" else " "
        "$mark${i.toString().padStart(2, '0')} $bits  ${Ssem.disassemble(store[i]).padEnd(7)} ${store[i]}"
    }

    /**
     * The store as the CRT showed it: a dot per set bit on a 32×32 grid, rows top to bottom, bit 0
     * at the left, with the row [ci] points at tinted, plus the accumulator as a row beneath.
     * Pass the result to `lines(...)`.
     *
     * With a [trace] (one of [writes], for example `lastWriteTo(28)`), the written row and the
     * `STO` row that wrote it are outlined in blue and joined by a bracket to the right of the
     * store, so a read can be followed back to its write.
     */
    fun crt(cell: Double = 10.0, trace: SsemWrite? = null): List<FLine> {
        val right = if (trace != null) 36 * cell else 33 * cell
        val bg = FLine().apply {
            moveTo(-cell, -cell).lineTo(right, -cell).lineTo(right, 35 * cell).lineTo(-cell, 35 * cell).close()
            filled = true; stroked = false; color = vec(0.02, 0.06, 0.03, 1.0)
        }
        val on = FLine().apply { filled = true; stroked = false; color = vec(0.45, 1.0, 0.55, 1.0) }
        val cur = FLine().apply { filled = true; stroked = false; color = vec(1.0, 0.8, 0.3, 1.0) }
        val off = FLine().apply { filled = true; stroked = false; color = vec(0.12, 0.25, 0.14, 1.0) }
        fun dot(target: FLine, col: Int, row: Double, big: Boolean) {
            val r = if (big) cell * 0.38 else cell * 0.12
            val x = col * cell + cell / 2; val y = row * cell + cell / 2
            target.moveTo(x - r, y - r).lineTo(x + r, y - r).lineTo(x + r, y + r).lineTo(x - r, y + r).close()
        }
        for (row in 0 until 32) for (b in 0 until 32) {
            val set = (store[row] ushr b) and 1 == 1
            dot(if (!set) off else if (row == ci) cur else on, b, row.toDouble(), set)
        }
        for (b in 0 until 32) {
            val set = (a ushr b) and 1 == 1
            dot(if (set) on else off, b, 33.0, set)
        }
        val dots = listOf(bg, off, on, cur)
        if (trace == null) return dots
        val blue = vec(0.4, 0.75, 1.0, 1.0)
        fun outline(row: Int) = FLine().apply {
            moveTo(0.0, row * cell).lineTo(32 * cell, row * cell).lineTo(32 * cell, (row + 1) * cell)
                .lineTo(0.0, (row + 1) * cell).close()
            color = blue; thickness = 1.5
        }
        val y0 = (trace.fromLine + 0.5) * cell
        val y1 = (trace.line + 0.5) * cell
        val bracket = FLine().apply {
            moveTo(32 * cell, y0).lineTo(34 * cell, y0).lineTo(34 * cell, y1).lineTo(32 * cell, y1)
            // arrowhead pointing into the written row
            moveTo(32.8 * cell, y1 - 0.5 * cell).lineTo(32 * cell, y1).lineTo(32.8 * cell, y1 + 0.5 * cell)
            color = blue; thickness = 1.5
        }
        return dots + listOf(outline(trace.fromLine), outline(trace.line), bracket)
    }
}
