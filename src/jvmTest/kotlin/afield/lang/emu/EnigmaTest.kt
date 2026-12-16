package afield.lang.emu

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Enigma I against published test vectors, the double step, the period and the crib search. */
class EnigmaTest {
    /** The standard check: rotors I II III, reflector B, rings AAA, start AAA, AAAAA gives BDZGO. */
    @Test
    fun publishedVectors() {
        assertEquals("BDZGO", Enigma.Machine(positions = "AAA").encipher("AAAAA"))
        assertEquals("EWTYX", Enigma.Machine(positions = "AAA", rings = "BBB").encipher("AAAAA"))
        assertEquals("ILBDAAMTAZ", Enigma.Machine(positions = "AAA").encipher("HELLOWORLD"))
    }

    /** The middle rotor steps on two presses in a row, and takes the left one with it. */
    @Test
    fun doubleStep() {
        assertEquals(listOf("ADU", "ADV", "AEW", "BFX", "BFY"), Enigma.windowsAfter(listOf("I", "II", "III"), "ADU", 4))
    }

    /** 26 · 25 · 26 positions before the windows repeat, for every rotor order of I-III. */
    @Test
    fun period() {
        for (order in listOf(listOf("I", "II", "III"), listOf("III", "I", "II"), listOf("II", "III", "I"))) assertEquals(16900, Enigma.period(order))
    }

    /** At every position the machine is an involution with no fixed point, with and without a plugboard. */
    @Test
    fun selfInverseAndNoLetterToItself() {
        val m = Enigma.Machine(listOf("II", "IV", "V"), "BLA", "BUL", "AV BS CG DL FU HZ IN KM OW RX")
        repeat(300) {
            m.step()
            for (c in 0 until 26) {
                val e = m.scramble(c)
                assertTrue(e != c)
                assertEquals(c, m.scramble(e))
            }
        }
        val text = "WETTERVORHERSAGEBISKAYA"
        val cipher = Enigma.Machine(listOf("II", "IV", "V"), "BLA", "BUL", "AV BS CG DL FU HZ IN KM OW RX").encipher(text)
        assertEquals(text, Enigma.Machine(listOf("II", "IV", "V"), "BLA", "BUL", "AV BS CG DL FU HZ IN KM OW RX").encipher(cipher))
    }

    /** Sliding a crib rules out the true offset never, and the plugboard-free search finds the start. */
    @Test
    fun cribSearch() {
        val plain = "KEINEBESONDERENEREIGNISSEWETTERBERICHT"
        val cipher = Enigma.Machine(positions = "QEV").encipher(plain)
        val al = Enigma.cribAlignments(cipher, "WETTERBERICHT")
        assertTrue(al.first { it.offset == plain.indexOf("WETTER") }.possible)
        assertTrue(al.any { !it.possible })
        assertTrue("QEV" in Enigma.searchStart(cipher, "WETTERBERICHT", plain.indexOf("WETTER")))
    }
}
