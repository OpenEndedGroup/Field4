package afield.math.coding

import java.math.BigInteger
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.log2
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ArithmeticCodingTest {
    /** A model whose shares change wildly with the past: often one symbol has nearly everything and the rest have 1. */
    private class Lopsided(val seed: Int, n: Int) : SymbolModel {
        override val symbols = List(n) { "s$it" }

        override fun shares(before: IntArray, count: Int): IntArray {
            var h = seed
            for (i in maxOf(0, count - 3) until count) h = h * 31 + before[i]
            val random = Random(h * 31 + count)
            return when (random.nextInt(4)) {
                0 -> IntArray(symbols.size) { 1 }.also { it[random.nextInt(it.size)] += WHOLE - it.size }
                1 -> wholeShares(DoubleArray(symbols.size) { 1.0 })
                else -> wholeShares(DoubleArray(symbols.size) { Math.pow(random.nextDouble(), 8.0) })
            }
        }
    }

    private fun check(model: SymbolModel, message: IntArray, what: String) {
        val bits = model.encode(message)
        assertContentEquals(message, model.decode(bits, message.size), what)
        val price = model.price(message)
        // One shift of a 32-bit register can lose a little of the range, so allow a thousandth of a bit a symbol.
        assertTrue(bits.size <= price + 2 + 0.001 * message.size + 1e-6, "$what: ${bits.size} bits for a price of $price")
        assertTrue(bits.size >= price - 0.001 * message.size - 1e-6, "$what: ${bits.size} bits is less than the price $price")
    }

    @Test
    fun everyMessageComesBack() {
        val random = Random(4)
        repeat(3000) { k ->
            val model = Lopsided(k, 2 + random.nextInt(120))
            val length = if (k % 50 == 0) random.nextInt(3000) else random.nextInt(40)
            // Half the messages are likely ones and half are any symbols at all, most of them nearly impossible.
            val message = if (k % 2 == 0) model.babble(length, random) else IntArray(length) { random.nextInt(model.symbols.size) }
            check(model, message, "message $k")
        }
    }

    @Test
    fun theFirstAndLastSymbolsAndTheLeastLikelyComeBack() {
        for (n in listOf(1, 2, 3, 127)) {
            for (favourite in setOf(0, n / 2, n - 1)) {
                val model = object : SymbolModel {
                    override val symbols = List(n) { "$it" }
                    override fun shares(before: IntArray, count: Int) = IntArray(n) { 1 }.also { it[favourite] += WHOLE - n }
                }
                for (length in listOf(0, 1, 2, 500)) for (s in setOf(0, n / 2, n - 1)) check(model, IntArray(length) { s }, "$length of $s, favourite $favourite of $n")
            }
        }
    }

    @Test
    fun aBookComesBack() {
        val book = mobyDick()
        val letters = ContextModel.ofText(book.take(700_000))
        val unread = letters.idsOf(letters.tidy(book.takeLast(20_000)))
        assertTrue(unread.size > 19_000)
        check(letters, unread, "the end of Moby-Dick")
        val each = letters.price(unread) / unread.size
        assertTrue(each in 1.8..2.4, "bits a letter: $each")
    }

    @Test
    fun theIntervalIsTheNumberOfTheMessage() {
        val random = Random(9)
        repeat(400) { k ->
            val model = Lopsided(k, 2 + random.nextInt(60))
            val message = if (k % 2 == 0) model.babble(random.nextInt(60), random) else IntArray(random.nextInt(30)) { random.nextInt(model.symbols.size) }
            val stretch = model.interval(message)
            assertEquals(model.price(message), stretch.bits, 1e-6)
            // A whole cell of 2^-k must fit, so it takes the price rounded up, or one more.
            val binary = stretch.shortestBinary()
            assertTrue(binary.length in ceil(stretch.bits - 1e-9).toInt()..ceil(stretch.bits + 1 + 1e-9).toInt(), "${binary.length} bits for ${stretch.bits}")
            if (message.isEmpty()) return@repeat
            val digits = stretch.shortestDecimal().removePrefix("0.")
            // Every number that begins with these digits says the message, and one digit fewer does not.
            assertContentEquals(message, model.read(digits, message.size), "message $k from $digits")
            assertContentEquals(message, model.read(digits + "9".repeat(20), message.size))
            assertContentEquals(message, model.read(digits + "0".repeat(20), message.size))
            for (d in 0..9) if (digits.length > 1) {
                val cut = digits.dropLast(1)
                assertTrue(model.read(cut, message.size).size < message.size, "message $k needs all of $digits")
            }
            assertTrue(stretch.startDecimal(12) <= stretch.endDecimal(12))
        }
    }

    @Test
    fun intervalsOfDifferentMessagesDoNotOverlapAndFillTheLine() {
        val model = Lopsided(3, 5)
        val all = (0 until 125).map { intArrayOf(it / 25, it / 5 % 5, it % 5) }.map { model.interval(it) }
        var end = BigInteger.ZERO
        for (one in all) {
            assertEquals(end, one.start)
            end = one.start + one.length
        }
        assertEquals(BigInteger.ONE.shiftLeft(all[0].scale), end)
    }

    @Test
    fun sharesAlwaysAddUp() {
        val random = Random(1)
        repeat(2000) {
            val weights = DoubleArray(1 + random.nextInt(127)) { if (random.nextInt(3) == 0) 0.0 else Math.pow(random.nextDouble(), 20.0) }
            val shares = wholeShares(weights)
            assertEquals(WHOLE, shares.sum())
            assertTrue(shares.all { it >= 1 })
        }
        assertFailsWith<IllegalArgumentException> { wholeShares(doubleArrayOf(Double.NaN)) }
    }

    @Test
    fun aFloorRaisesTheUnlikelyAndStillAddsUp() {
        val letters = ContextModel.ofText(mobyDick().take(50_000), ContextModel.PLAIN)
        val raised = letters.withFloor(0.002)
        val before = letters.idsOf("the whale ")
        val shares = raised.shares(before)
        assertEquals(WHOLE, shares.sum())
        val n = letters.symbols.size
        assertTrue(shares.min() >= 0.002 / (1 + 0.002 * n) * WHOLE - 1, "${shares.min()}")
        check(raised, letters.idsOf("zzzz qqqq the whale"), "with a floor")
    }

    @Test
    fun huffmanCodesComeBackAndCostAtLeastTheEntropy() {
        val random = Random(2)
        repeat(300) {
            val n = 1 + random.nextInt(60)
            val message = IntArray(1 + random.nextInt(500)) { (n * Math.pow(random.nextDouble(), 3.0)).toInt() }
            val counts = IntArray(n).also { c -> message.forEach { c[it]++ } }
            val code = HuffmanCode(counts)
            val bits = code.encode(message)
            assertEquals(code.size(message), bits.size.toLong())
            assertContentEquals(message, code.decode(bits))
            val entropy = message.sumOf { -log2(counts[it].toDouble() / message.size) }
            assertTrue(bits.size >= entropy - 1e-6)
            assertTrue(bits.size <= entropy + message.size)
            // No code is the start of another.
            val used = code.codes.filter { it.isNotEmpty() }
            assertTrue(used.none { a -> used.any { b -> a !== b && b.startsWith(a) } })
        }
    }

    @Test
    fun bitsArePackedInOrder() {
        val bits = BitWriter().apply { "1011000111".forEach { put(it - '0') } }.done()
        assertEquals("1011000111", bits.toString())
        assertContentEquals(byteArrayOf(0b10110001.toByte(), 0b11000000.toByte()), bits.toByteArray())
        assertEquals(0, bits[10])
        assertTrue(abs(bits.size - 10) == 0)
    }
}
