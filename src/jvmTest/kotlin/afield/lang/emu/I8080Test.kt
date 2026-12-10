package afield.lang.emu

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The 8080 core and its Altair 88-SIO: encodings, a terminal hello world, a call/loop program, and the write trace. */
class I8080Test {
    private val hello = """
                LXI H, msg
        next:   MOV A, M
                ORA A
                JZ done
        wait:   IN 0
                ANI 80h
                JNZ wait
                MOV A, M
                OUT 1
                INX H
                JMP next
        done:   HLT
        msg:    DB "HELLO, WORLD", 13, 10, 0
    """

    @Test
    fun encodesLikeIntel() {
        val m = I8080.assemble("MVI A, 0x41\nMOV B, A\nLXI SP, 1234h\nJNZ 0x0100\nOUT 1\nHLT")
        assertEquals(listOf(0x3E, 0x41, 0x47, 0x31, 0x34, 0x12, 0xC2, 0x00, 0x01, 0xD3, 0x01, 0x76), (0 until 12).map { m[it] })
        assertFailsWith<IllegalArgumentException> { I8080.assemble("FROB A") }
    }

    @Test
    fun altairHelloWorld() {
        val altair = I8080Machine(I8080.assemble(hello))
        altair.run()
        assertTrue(altair.halted)
        assertEquals("HELLO, WORLD\r\n", altair.terminal.toString())
    }

    @Test
    fun callsLoopsAndTracesWrites() {
        // sum 1..10 into 0x0200 via a subroutine, with an echo of one input character
        val m = I8080Machine(I8080.assemble("""
                    LXI SP, 0x1000
                    MVI B, 10
                    MVI A, 0
            loop:   CALL addb
                    DCR B
                    JNZ loop
                    STA total
                    IN 1
                    OUT 1
                    HLT
            addb:   ADD B
                    RET
            total   EQU 0x0200
        """))
        m.input.add('x')
        m.run()
        assertEquals(55, m.memory[0x200])
        assertEquals("x", m.terminal.toString())
        val w = m.writes.last { it.address == 0x200 }
        assertEquals(55, w.value)
        assertEquals(listOf(0x00, 0x02), listOf(m.memory[w.pc + 1], m.memory[w.pc + 2]))
        assertEquals(0x32, m.memory[w.pc])
    }

    @Test
    fun daaAddsPackedBcd() {
        fun bcd(x: Int, y: Int): I8080Machine = I8080Machine(I8080.assemble("MVI A, $x\nADI $y\nDAA\nHLT")).also { it.run() }
        bcd(0x38, 0x45).let { assertEquals(0x83, it.a); assertTrue(!it.carry) }   // 38 + 45 = 83
        bcd(0x09, 0x09).let { assertEquals(0x18, it.a); assertTrue(!it.carry) }   // low-nibble carry: needs aux carry
        bcd(0x99, 0x01).let { assertEquals(0x00, it.a); assertTrue(it.carry && it.zero) }
        bcd(0x75, 0x48).let { assertEquals(0x23, it.a); assertTrue(it.carry) }    // 75 + 48 = 123
    }

    @Test
    fun auxCarryRoundTripsThroughPsw() {
        val m = I8080Machine(I8080.assemble("LXI SP, 0x1000\nMVI A, 0x0F\nADI 1\nPUSH PSW\nPOP B\nHLT"))
        m.run()
        assertTrue(m.auxCarry)
        assertEquals(0x10, m.r[1] and 0x10)
        assertEquals(0, I8080Machine(I8080.assemble("INR A\nHLT")).also { it.run() }.let { if (it.auxCarry) 1 else 0 })
    }

    @Test
    fun runOnAHaltedMachineTakesNoSteps() {
        val m = I8080Machine(I8080.assemble("HLT"))
        assertEquals(1, m.run())
        assertEquals(0, m.run())
    }
}
