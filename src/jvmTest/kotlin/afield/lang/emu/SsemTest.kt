package afield.lang.emu

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The Manchester Baby core: assembler word layout, a countdown, the highest-factor search, the write trace and the CRT. */
class SsemTest {
    private val countdown = """
        01 LDN 20
        02 STO 21
        03 LDN 21
        04 SUB 22
        05 STO 20
        06 CMP
        07 JMP 23
        08 STP
        20 NUM 5
        22 NUM 1
        23 NUM 0
    """

    @Test
    fun assemblesTheOriginalWordLayout() {
        val store = Ssem.assemble("01 LDN 20\n STO 21 ; comment\n03 STP\n04 BNUM 101")
        assertEquals(20 or (2 shl 13), store[1])
        assertEquals(21 or (3 shl 13), store[2])
        assertEquals(7 shl 13, store[3])
        assertEquals(5, store[4])
        assertEquals("STO 21", Ssem.disassemble(store[2]))
        assertFailsWith<IllegalArgumentException> { Ssem.assemble("01 FOO 3") }
    }

    @Test
    fun countdownStopsBelowZero() {
        val m = SsemMachine(Ssem.assemble(countdown))
        m.run()
        assertTrue(m.stopped)
        assertEquals(-1, m.store[20])
        assertEquals(8, m.ci)
        val w = m.lastWriteTo(20)!!
        assertEquals(5, w.fromLine)
        assertEquals(0, w.old)
    }

    @Test
    fun highestFactorLikeKilburn1948() {
        val program = Ssem.assemble(
            """
            01 LDN 27
            02 STO 31
            03 LDN 31
            04 STO 29
            05 LDN 29
            06 STO 31
            07 LDN 31
            08 SUB 28
            09 STO 29
            10 CMP
            11 JMP 23
            12 LDN 29
            13 SUB 28
            14 CMP
            15 STP
            16 LDN 28
            17 STO 31
            18 LDN 31
            19 SUB 30
            20 STO 28
            21 JMP 22
            22 NUM 0
            23 NUM 4
            27 NUM 262144
            28 NUM 262143
            30 NUM 1
            """,
        )
        val m = SsemMachine(program)
        m.run(10_000_000)
        assertTrue(m.stopped)
        assertEquals(131072, m.store[28])
        assertTrue(m.steps > 1_000_000, "steps ${m.steps}")
    }

    @Test
    fun crtDrawsOneDotPerSetBit() {
        val m = SsemMachine(Ssem.assemble("00 NUM 7"))
        val lines = m.crt()
        assertEquals(4, lines.size)
        // three set bits in row 0, which is also the current row (ci = 0): five nodes per dot
        assertEquals(15, lines[3].nodes.size)
        assertTrue(m.listing().startsWith(">00 1110000"))
    }

    @Test
    fun traceAddsOutlinesAndABracket() {
        val m = SsemMachine(Ssem.assemble(countdown))
        m.run()
        assertEquals(7, m.crt(trace = m.lastWriteTo(20)).size)
    }

    @Test
    fun runOnAStoppedMachineTakesNoSteps() {
        val baby = SsemMachine(Ssem.assemble("1 STP"))
        assertEquals(1, baby.run())
        assertEquals(0, baby.run())
    }
}
