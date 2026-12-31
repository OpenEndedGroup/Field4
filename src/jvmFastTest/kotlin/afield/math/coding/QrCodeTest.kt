package afield.math.coding

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QrCodeTest {
    private fun read(code: QrCode, seen: (x: Int, y: Int) -> Boolean = { x, y -> code[x, y] }) = QrCode.read(code.size, seen)

    @Test
    fun everySizeLevelAndMaskReadsBack() {
        val sizes = mutableSetOf<Int>()
        // The most bytes that each size holds at level H.
        for (level in QrLevel.entries) for (length in listOf(7, 14, 24, 34, 44, 58, 64, 84, 98, 119)) {
            val text = (0 until length).map { ' ' + it % 95 }.joinToString("")
            for (mask in 0..7) {
                val code = QrCode.of(text, level, mask)
                val read = read(code)
                assertEquals(text, read.text, "$code")
                assertEquals(0, read.wrong)
                sizes += code.version
            }
        }
        assertEquals((1..10).toSet(), sizes)
    }

    @Test
    fun aTextInAnyAlphabetReadsBack() {
        for (text in listOf("naïve", "猫", "a 🐈 on the rail")) assertEquals(text, read(QrCode.of(text)).text)
    }

    /** The parts a reader finds first: the three corners, the dotted lines between them and the one square that is always dark. */
    @Test
    fun theCornersAndDottedLinesAreWhereAReaderLooks() {
        for (text in listOf("a", "https://openendedgroup.com", "x".repeat(100))) {
            val code = QrCode.of(text, QrLevel.H)
            val n = code.size
            assertEquals(17 + 4 * code.version, n)
            for ((x0, y0) in listOf(0 to 0, n - 7 to 0, 0 to n - 7)) for (y in 0..6) for (x in 0..6) {
                val ring = maxOf(kotlin.math.abs(x - 3), kotlin.math.abs(y - 3))
                assertEquals(ring != 2, code[x0 + x, y0 + y], "corner at $x0, $y0")
            }
            for (i in 8 until n - 8) {
                assertEquals(i % 2 == 0, code[i, 6])
                assertEquals(i % 2 == 0, code[6, i])
            }
            assertTrue(code[8, n - 8])
        }
    }

    @Test
    fun wrongBytesAreMendedUpToTheLimitOfEachBlock() {
        val text = "https://openendedgroup.com"
        val code = QrCode.of(text, QrLevel.H)
        assertEquals(100, code.bytes)
        assertEquals(36, code.data)
        val random = Random(5)
        // Turning over one square of a byte makes that byte wrong. The bytes of its four blocks are dealt out in turn.
        fun square(byte: Int) = (0 until code.size).flatMap { y -> (0 until code.size).map { x -> x to y } }.filter { (x, y) -> code.byteAt(x, y) == byte }
        val limit = read(code).limit
        assertEquals(8, limit)
        for (wrong in 1..limit) {
            // The spares start at 36, and every fourth one belongs to the same block.
            val hit = (0 until 16).shuffled(random).take(wrong).map { square(36 + 4 * it).random(random) }.toSet()
            val read = read(code) { x, y -> code[x, y] != ((x to y) in hit) }
            assertEquals(text, read.text)
            assertEquals(wrong, read.wrong)
            assertEquals(listOf(wrong, 0, 0, 0), read.blocks)
        }
        val tooMany = (0..limit).map { square(36 + 4 * it).first() }.toSet()
        val read = read(code) { x, y -> code[x, y] != ((x to y) in tooMany) }
        assertNull(read.text)
        assertNull(read.blocks[0])
    }

    @Test
    fun aDrawingOverTheMiddleIsOnlyDamage() {
        val code = QrCode.of("https://openendedgroup.com", QrLevel.H)
        val middle = code.size / 2.0
        val read = read(code) { x, y -> if (kotlin.math.hypot(x + 0.5 - middle, y + 0.5 - middle) < 5) true else code[x, y] }
        assertEquals("https://openendedgroup.com", assertNotNull(read.text))
        assertTrue(read.wrong > 0)
    }

    @Test
    fun aTextThatDoesNotFitIsRefused() {
        assertFailsWith<IllegalArgumentException> { QrCode.of("x".repeat(400), QrLevel.H) }
    }

    @Test
    fun theLineHasARectangleForWhatIsDark() {
        val code = QrCode.of("a")
        val bounds = code.toFLine(cell = 2.0, x0 = 10.0, y0 = 20.0).nodes.mapNotNull { it.toOrNull }
        assertEquals(10.0, bounds.minOf { it.x.toDouble() }, 1e-6)
        assertEquals(20.0, bounds.minOf { it.y.toDouble() }, 1e-6)
        assertEquals(10.0 + 2 * code.size, bounds.maxOf { it.x.toDouble() }, 1e-6)
        assertEquals(20.0 + 2 * code.size, bounds.maxOf { it.y.toDouble() }, 1e-6)
    }
}
