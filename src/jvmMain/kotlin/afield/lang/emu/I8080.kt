@file:afield.runtime.completion.CompletionCategory("Simulation")

package afield.lang.emu

/**
 * An Intel 8080 and an Altair 8800 serial board, in the same shape as the Manchester Baby in
 * `Ssem.kt`: [I8080.assemble] turns a box string into bytes, [I8080Machine] steps or runs them, and
 * memory, registers and the terminal are fields you read directly.
 *
 * ```kotlin
 * val altair = I8080Machine(I8080.assemble("""
 *             LXI H, msg
 *     next:   MOV A, M
 *             ORA A
 *             JZ done
 *     wait:   IN 0          ; 88-SIO status: bit 7 low when the terminal can take a byte
 *             ANI 80h
 *             JNZ wait
 *             MOV A, M
 *             OUT 1         ; 88-SIO data: one character to the terminal
 *             INX H
 *             JMP next
 *     done:   HLT
 *     msg:    DB "HELLO, WORLD", 13, 10, 0
 * """))
 * altair.run()
 * println(altair.terminal)
 * ```
 *
 * The core is written from Intel's 8080 instruction set and covers every documented opcode,
 * including `DAA` and the auxiliary-carry flag it reads. The Altair side is one 88-SIO serial board on ports
 * 0 (status) and 1 (data): `OUT 1` appends to [I8080Machine.terminal] and `IN 1` reads
 * [I8080Machine.input]. Nothing is copied from emuStudio.
 */
object I8080 {
    private val regs = listOf("B", "C", "D", "E", "H", "L", "M", "A")
    private val pairs = listOf("B", "D", "H", "SP")
    private val pushPairs = listOf("B", "D", "H", "PSW")
    private val alu = listOf("ADD", "ADC", "SUB", "SBB", "ANA", "XRA", "ORA", "CMP")
    private val aluImm = listOf("ADI", "ACI", "SUI", "SBI", "ANI", "XRI", "ORI", "CPI")
    private val conds = listOf("NZ", "Z", "NC", "C", "PO", "PE", "P", "M")
    private val implied = mapOf(
        "NOP" to 0x00, "HLT" to 0x76, "RET" to 0xC9, "XCHG" to 0xEB, "XTHL" to 0xE3, "PCHL" to 0xE9,
        "SPHL" to 0xF9, "RLC" to 0x07, "RRC" to 0x0F, "RAL" to 0x17, "RAR" to 0x1F, "CMA" to 0x2F,
        "STC" to 0x37, "CMC" to 0x3F, "EI" to 0xFB, "DI" to 0xF3, "DAA" to 0x27,
    )

    /**
     * Assembles 8080 source into a 64 KiB memory image. A line is `[label:] MNEMONIC operands`,
     * comments start with `;`. Numbers are decimal, `0x1F`, `1Fh` or `'c'`; a label or an
     * `EQU` name stands for its address or value. `ORG n` moves the assembly address and `DB`
     * takes numbers and double-quoted strings. Throws [IllegalArgumentException] naming the line.
     */
    fun assemble(source: String): IntArray {
        val lines = source.lines().map { it.substringBefore(';').trim() }
        val symbols = mutableMapOf<String, Int>()
        val memory = IntArray(65536)
        for (pass in 0..1) {
            var pc = 0
            lines.forEachIndexed { i, raw ->
                fun fail(why: String): Nothing = throw IllegalArgumentException("line ${i + 1} '${source.lines()[i].trim()}': $why")
                var text = raw
                val colon = Regex("^([A-Za-z_][A-Za-z0-9_]*):").find(text)
                if (colon != null) {
                    if (pass == 0) symbols[colon.groupValues[1].uppercase()] = pc
                    text = text.substring(colon.range.last + 1).trim()
                }
                if (text.isEmpty()) return@forEachIndexed
                val equ = Regex("^([A-Za-z_][A-Za-z0-9_]*)\\s+EQU\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)
                if (equ != null) {
                    symbols[equ.groupValues[1].uppercase()] = value(equ.groupValues[2], symbols, pass) ?: fail("bad EQU value")
                    return@forEachIndexed
                }
                val op = text.substringBefore(' ').substringBefore('\t').uppercase()
                val args = splitArgs(text.substring(op.length).trim())
                fun v(k: Int): Int = value(args.getOrNull(k) ?: fail("missing operand"), symbols, pass) ?: fail("unknown value ${args[k]}")
                fun reg(k: Int): Int = regs.indexOf(args.getOrNull(k)?.uppercase()).takeIf { it >= 0 } ?: fail("expected a register")
                fun pair(k: Int, from: List<String>): Int = from.indexOf(args.getOrNull(k)?.uppercase()).takeIf { it >= 0 } ?: fail("expected a register pair")
                val bytes: List<Int> = when {
                    op == "ORG" -> { pc = v(0); emptyList() }
                    op == "DB" -> args.flatMap { a ->
                        if (a.length >= 2 && a.startsWith('"') && a.endsWith('"')) a.substring(1, a.length - 1).map { it.code }
                        else listOf(value(a, symbols, pass) ?: fail("unknown value $a"))
                    }
                    op == "DW" -> args.flatMap { a -> (value(a, symbols, pass) ?: fail("unknown value $a")).let { listOf(it and 0xFF, (it shr 8) and 0xFF) } }
                    op in implied -> listOf(implied.getValue(op))
                    op == "MOV" -> listOf(0x40 or (reg(0) shl 3) or reg(1)).also { if (it[0] == 0x76) fail("MOV M, M is HLT") }
                    op == "MVI" -> listOf(0x06 or (reg(0) shl 3), v(1))
                    op == "INR" -> listOf(0x04 or (reg(0) shl 3))
                    op == "DCR" -> listOf(0x05 or (reg(0) shl 3))
                    op == "LXI" -> word(0x01 or (pair(0, pairs) shl 4), v(1))
                    op == "INX" -> listOf(0x03 or (pair(0, pairs) shl 4))
                    op == "DCX" -> listOf(0x0B or (pair(0, pairs) shl 4))
                    op == "DAD" -> listOf(0x09 or (pair(0, pairs) shl 4))
                    op == "PUSH" -> listOf(0xC5 or (pair(0, pushPairs) shl 4))
                    op == "POP" -> listOf(0xC1 or (pair(0, pushPairs) shl 4))
                    op == "LDAX" -> listOf(0x0A or (pair(0, pairs).also { if (it > 1) fail("LDAX takes B or D") } shl 4))
                    op == "STAX" -> listOf(0x02 or (pair(0, pairs).also { if (it > 1) fail("STAX takes B or D") } shl 4))
                    op == "LDA" -> word(0x3A, v(0))
                    op == "STA" -> word(0x32, v(0))
                    op == "LHLD" -> word(0x2A, v(0))
                    op == "SHLD" -> word(0x22, v(0))
                    op == "IN" -> listOf(0xDB, v(0))
                    op == "OUT" -> listOf(0xD3, v(0))
                    op == "RST" -> listOf(0xC7 or ((v(0) and 7) shl 3))
                    op in alu -> listOf(0x80 or (alu.indexOf(op) shl 3) or reg(0))
                    op in aluImm -> listOf(0xC6 or (aluImm.indexOf(op) shl 3), v(0))
                    op == "JMP" -> word(0xC3, v(0))
                    op == "CALL" -> word(0xCD, v(0))
                    op.length > 1 && op[0] == 'J' && op.substring(1) in conds -> word(0xC2 or (conds.indexOf(op.substring(1)) shl 3), v(0))
                    op.length > 1 && op[0] == 'C' && op.substring(1) in conds -> word(0xC4 or (conds.indexOf(op.substring(1)) shl 3), v(0))
                    op.length > 1 && op[0] == 'R' && op.substring(1) in conds -> listOf(0xC0 or (conds.indexOf(op.substring(1)) shl 3))
                    else -> fail("unknown instruction $op")
                }
                for (b in bytes) memory[pc++ and 0xFFFF] = b and 0xFF
            }
        }
        return memory
    }

    private fun word(opcode: Int, v: Int) = listOf(opcode, v and 0xFF, (v shr 8) and 0xFF)

    private fun splitArgs(s: String): List<String> {
        if (s.isEmpty()) return emptyList()
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var quote: Char? = null
        for (c in s) {
            if (quote != null) { cur.append(c); if (c == quote) quote = null; continue }
            when (c) {
                '"', '\'' -> { quote = c; cur.append(c) }
                ',' -> { out += cur.toString().trim(); cur.clear() }
                else -> cur.append(c)
            }
        }
        out += cur.toString().trim()
        return out
    }

    private fun value(token: String, symbols: Map<String, Int>, pass: Int): Int? {
        val t = token.trim()
        return when {
            t.length == 3 && t[0] == '\'' && t[2] == '\'' -> t[1].code
            t.startsWith("0x", ignoreCase = true) -> t.substring(2).toIntOrNull(16)
            t.endsWith("h", ignoreCase = true) && t[0].isDigit() -> t.dropLast(1).toIntOrNull(16)
            t.toIntOrNull() != null -> t.toInt()
            symbols.containsKey(t.uppercase()) -> symbols.getValue(t.uppercase())
            pass == 0 && Regex("[A-Za-z_][A-Za-z0-9_]*").matches(t) -> 0
            else -> null
        }
    }
}

/**
 * A running 8080 with 64 KiB of [memory] and an Altair 88-SIO serial board: `OUT 1` writes a
 * character to [terminal], `IN 1` takes one from [input], and `IN 0` is the board's status (bit 7
 * low: ready to send; bit 0 low: a character is waiting).
 */
class I8080Machine(program: IntArray = IntArray(65536)) {
    /** Memory, 65536 bytes held as 0..255. */
    val memory: IntArray = program.copyOf(65536)
    /** Registers B, C, D, E, H, L, (unused), A, indexed as the 8080 encodes them. */
    val r = IntArray(8)
    var pc = 0
    var sp = 0
    var zero = false
    var sign = false
    var parity = false
    var carry = false
    /** Auxiliary carry: the carry out of bit 3, which `DAA` reads; bit 4 of the PSW. */
    var auxCarry = false
    var halted = false
        private set
    var steps = 0L
        private set
    /** Everything the program sent to the terminal. */
    val terminal = StringBuilder()
    /** Characters waiting for the program to read with `IN 1`. */
    val input = ArrayDeque<Char>()
    /** Every memory write as (step, pc of the writing instruction, address, value). */
    val writes = mutableListOf<I8080Write>()

    /** The accumulator. */
    val a: Int get() = r[7]
    /** The HL pair, the address `M` names. */
    val hl: Int get() = (r[4] shl 8) or r[5]

    private fun fetch(): Int = memory[pc].also { pc = (pc + 1) and 0xFFFF }
    private fun fetch16(): Int = fetch() or (fetch() shl 8)
    private fun write(addr: Int, v: Int, at: Int) {
        writes += I8080Write(steps, at, addr and 0xFFFF, v and 0xFF)
        memory[addr and 0xFFFF] = v and 0xFF
    }
    private fun get(i: Int): Int = if (i == 6) memory[hl] else r[i]
    private fun set(i: Int, v: Int, at: Int) { if (i == 6) write(hl, v, at) else r[i] = v and 0xFF }
    private fun getPair(p: Int): Int = if (p == 3) sp else (r[p * 2] shl 8) or r[p * 2 + 1]
    private fun setPair(p: Int, v: Int) {
        if (p == 3) sp = v and 0xFFFF else { r[p * 2] = (v shr 8) and 0xFF; r[p * 2 + 1] = v and 0xFF }
    }
    private fun flags(v: Int) {
        val b = v and 0xFF
        zero = b == 0; sign = b and 0x80 != 0; parity = Integer.bitCount(b) % 2 == 0
    }
    private fun psw(): Int = (if (sign) 0x80 else 0) or (if (zero) 0x40 else 0) or (if (auxCarry) 0x10 else 0) or (if (parity) 0x04 else 0) or 0x02 or (if (carry) 1 else 0)
    private fun push(v: Int, at: Int) { sp = (sp - 1) and 0xFFFF; write(sp, v shr 8, at); sp = (sp - 1) and 0xFFFF; write(sp, v, at) }
    private fun pop(): Int { val lo = memory[sp]; sp = (sp + 1) and 0xFFFF; val hi = memory[sp]; sp = (sp + 1) and 0xFFFF; return (hi shl 8) or lo }
    private fun cond(c: Int) = when (c) { 0 -> !zero; 1 -> zero; 2 -> !carry; 3 -> carry; 4 -> !parity; 5 -> parity; 6 -> !sign; else -> sign }
    private fun alu(op: Int, v: Int) {
        val x = r[7]
        when (op) {
            0, 1 -> {
                val c = if (op == 1 && carry) 1 else 0; val s = x + v + c
                auxCarry = (x and 0xF) + (v and 0xF) + c > 0xF; carry = s > 0xFF; r[7] = s and 0xFF; flags(s)
            }
            2, 3, 7 -> {
                // The 8080 subtracts by adding the complement, so aux carry is the carry out of that add.
                val b = if (op == 3 && carry) 1 else 0; val s = x - v - b
                auxCarry = (x and 0xF) + (v.inv() and 0xF) + (1 - b) > 0xF
                carry = s < 0; flags(s); if (op != 7) r[7] = s and 0xFF
            }
            4 -> { auxCarry = (x or v) and 0x08 != 0; r[7] = x and v; carry = false; flags(r[7]) }
            5 -> { r[7] = x xor v; carry = false; auxCarry = false; flags(r[7]) }
            6 -> { r[7] = x or v; carry = false; auxCarry = false; flags(r[7]) }
        }
    }
    /** Decimal adjust: turns the binary sum of two packed-BCD bytes in A back into packed BCD. */
    private fun daa() {
        val x = r[7]; val lo = x and 0xF
        var add = if (lo > 9 || auxCarry) 0x06 else 0
        var cy = carry
        if ((x shr 4) > 9 || cy || ((x shr 4) >= 9 && lo > 9)) { add += 0x60; cy = true }
        auxCarry = lo + (add and 0xF) > 0xF
        r[7] = (x + add) and 0xFF; flags(r[7]); carry = cy
    }
    private fun portIn(port: Int): Int = when (port) {
        0 -> if (input.isEmpty()) 0x01 else 0x00
        1 -> input.removeFirstOrNull()?.code ?: 0
        else -> 0xFF
    }
    private fun portOut(port: Int, v: Int) { if (port == 1) terminal.append(v.toChar()) }

    /** Runs one instruction; returns false (and does nothing) once halted. */
    fun step(): Boolean {
        if (halted) return false
        val at = pc
        val op = fetch()
        when {
            op == 0x76 -> halted = true
            op and 0xC0 == 0x40 -> set((op shr 3) and 7, get(op and 7), at)
            op and 0xC0 == 0x80 -> alu((op shr 3) and 7, get(op and 7))
            op and 0xC7 == 0xC6 -> alu((op shr 3) and 7, fetch())
            op and 0xC7 == 0x06 -> set((op shr 3) and 7, fetch(), at)
            op and 0xC7 == 0x04 -> { val d = (op shr 3) and 7; val v = (get(d) + 1) and 0xFF; set(d, v, at); flags(v); auxCarry = v and 0xF == 0 }
            op and 0xC7 == 0x05 -> { val d = (op shr 3) and 7; val v = (get(d) - 1) and 0xFF; set(d, v, at); flags(v); auxCarry = v and 0xF != 0xF }
            op and 0xCF == 0x01 -> setPair((op shr 4) and 3, fetch16())
            op and 0xCF == 0x03 -> setPair((op shr 4) and 3, getPair((op shr 4) and 3) + 1)
            op and 0xCF == 0x0B -> setPair((op shr 4) and 3, getPair((op shr 4) and 3) - 1)
            op and 0xCF == 0x09 -> { val s = hl + getPair((op shr 4) and 3); carry = s > 0xFFFF; setPair(2, s) }
            op and 0xCF == 0xC5 -> { val p = (op shr 4) and 3; push(if (p == 3) (r[7] shl 8) or psw() else getPair(p), at) }
            op and 0xCF == 0xC1 -> {
                val p = (op shr 4) and 3; val v = pop()
                if (p == 3) { r[7] = v shr 8; sign = v and 0x80 != 0; zero = v and 0x40 != 0; parity = v and 0x04 != 0; auxCarry = v and 0x10 != 0; carry = v and 1 != 0 } else setPair(p, v)
            }
            op and 0xC7 == 0xC2 -> { val t = fetch16(); if (cond((op shr 3) and 7)) pc = t }
            op and 0xC7 == 0xC4 -> { val t = fetch16(); if (cond((op shr 3) and 7)) { push(pc, at); pc = t } }
            op and 0xC7 == 0xC0 -> if (cond((op shr 3) and 7)) pc = pop()
            op and 0xC7 == 0xC7 -> { push(pc, at); pc = op and 0x38 }
            else -> when (op) {
                0x00, 0xFB, 0xF3 -> {}
                0xC3 -> pc = fetch16()
                0xCD -> { val t = fetch16(); push(pc, at); pc = t }
                0xC9 -> pc = pop()
                0x0A, 0x1A -> r[7] = memory[getPair((op shr 4) and 1)]
                0x02, 0x12 -> write(getPair((op shr 4) and 1), r[7], at)
                0x3A -> r[7] = memory[fetch16()]
                0x32 -> write(fetch16(), r[7], at)
                0x2A -> { val ad = fetch16(); r[5] = memory[ad]; r[4] = memory[(ad + 1) and 0xFFFF] }
                0x22 -> { val ad = fetch16(); write(ad, r[5], at); write(ad + 1, r[4], at) }
                0xDB -> r[7] = portIn(fetch()) and 0xFF
                0xD3 -> portOut(fetch(), r[7])
                0xEB -> { val d = getPair(1); setPair(1, hl); setPair(2, d) }
                0xE3 -> { val lo = memory[sp]; val hi = memory[(sp + 1) and 0xFFFF]; write(sp, r[5], at); write(sp + 1, r[4], at); r[5] = lo; r[4] = hi }
                0xE9 -> pc = hl
                0xF9 -> sp = hl
                0x07 -> { carry = r[7] and 0x80 != 0; r[7] = ((r[7] shl 1) or (if (carry) 1 else 0)) and 0xFF }
                0x0F -> { carry = r[7] and 1 != 0; r[7] = (r[7] shr 1) or (if (carry) 0x80 else 0) }
                0x17 -> { val c = carry; carry = r[7] and 0x80 != 0; r[7] = ((r[7] shl 1) or (if (c) 1 else 0)) and 0xFF }
                0x1F -> { val c = carry; carry = r[7] and 1 != 0; r[7] = (r[7] shr 1) or (if (c) 0x80 else 0) }
                0x27 -> daa()
                0x2F -> r[7] = r[7].inv() and 0xFF
                0x37 -> carry = true
                0x3F -> carry = !carry
                else -> throw IllegalStateException("8080 opcode 0x${op.toString(16)} at 0x${at.toString(16)} is not implemented")
            }
        }
        steps++
        return !halted
    }

    /** Steps until `HLT` or [maxSteps]; returns the number of steps taken. */
    fun run(maxSteps: Int = 1_000_000): Int {
        if (halted) return 0
        var n = 0
        while (n < maxSteps && step()) n++
        return if (halted) n + 1 else n
    }

    /** [length] bytes of memory from [start] as a hex dump, sixteen to a line. */
    fun dump(start: Int, length: Int = 64): String = (start until start + length step 16).joinToString("\n") { row ->
        row.toString(16).padStart(4, '0') + "  " + (row until minOf(row + 16, start + length)).joinToString(" ") { memory[it and 0xFFFF].toString(16).padStart(2, '0') }
    }
}

/** One memory write by [I8080Machine.step]: the step, the address of the writing instruction, the address written and the byte. */
data class I8080Write(val step: Long, val pc: Int, val address: Int, val value: Int)
