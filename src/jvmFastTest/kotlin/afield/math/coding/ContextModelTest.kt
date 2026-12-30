package afield.math.coding

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ContextModelTest {
    /** PPM-D with exclusion written the slow way: look at every place in the reading and the message, one context at a time. */
    private fun slowly(n: Int, order: Int, memory: Int, reading: List<IntArray>, before: IntArray): DoubleArray {
        val p = DoubleArray(n)
        val done = BooleanArray(n)
        var left = 1.0
        for (k in minOf(order, before.size) downTo 0) {
            val tail = before.toList().takeLast(k)
            val counts = IntArray(n)
            fun look(text: IntArray, from: Int) {
                for (i in maxOf(from, k) until text.size) if (text.toList().subList(i - k, i) == tail) counts[text[i]]++
            }
            reading.forEach { look(it, 0) }
            look(before, before.size - memory)
            val live = (0 until n).filter { !done[it] && counts[it] > 0 }
            val total = live.sumOf { counts[it] }
            if (total == 0) continue
            for (s in live) {
                p[s] = left * (2 * counts[s] - 1) / (2.0 * total)
                done[s] = true
            }
            left *= live.size / (2.0 * total)
        }
        val rest = done.count { !it }
        for (s in 0 until n) if (!done[s]) p[s] = left / rest
        return p
    }

    @Test
    fun agreesWithCountingByHand() {
        val random = Random(7)
        repeat(300) { k ->
            val n = 2 + random.nextInt(6)
            val order = random.nextInt(6)
            val memory = listOf(0, 5, 4096).random(random)
            val reading = List(random.nextInt(3)) { IntArray(random.nextInt(80)) { random.nextInt(n) } }
            val model = ContextModel(List(n) { "$it" }, reading, order, memory)
            val before = IntArray(random.nextInt(30)) { random.nextInt(n) }
            // Added up in another order, a share can round the other way.
            val expected = wholeShares(slowly(n, order, memory, reading, before))
            val shares = model.shares(before)
            for (s in 0 until n) assertTrue(abs(expected[s] - shares[s]) <= n, "case $k: ${expected.toList()} and ${shares.toList()}")
        }
    }

    @Test
    fun theLargestAlphabetAtTheGreatestOrder() {
        val n = ContextModel.MOST
        val random = Random(3)
        val reading = IntArray(4000) { if (it % 7 == 0) random.nextInt(n) else n - 1 }
        val model = ContextModel(List(n) { "$it" }, listOf(reading), order = 8, memory = 0)
        val before = IntArray(12) { n - 1 }
        assertContentEquals(wholeShares(slowly(n, 8, 0, listOf(reading), before)), model.shares(before))
        val message = model.babble(400, random)
        assertContentEquals(message, model.decode(model.encode(message), message.size))
    }

    @Test
    fun onlyThePastItIsGivenCounts() {
        val letters = ContextModel.ofText(mobyDick().take(30_000), ContextModel.PLAIN)
        val text = letters.idsOf("the captain of the zephyrquill saw the zephyrquill")
        for (i in listOf(0, 1, 5, 30, text.size)) assertContentEquals(letters.shares(text.copyOf(i)), letters.shares(text, i))
        // The second time it sees a made-up word it knows it.
        val prices = letters.prices(text)
        val first = prices.slice(15..25).sum()
        val second = prices.slice(39..49).sum()
        assertTrue(second < 0.7 * first, "$first then $second")
    }

    @Test
    fun tidyKeepsToTheLettersItKnows() {
        val plain = ContextModel.ofText("a", ContextModel.PLAIN)
        assertEquals("ishmael's \"cafe\" - ae... ok", plain.tidy("Ishmael’s “Café” — æ… ✳ok"))
        assertEquals("one two", plain.tidy("one\n\ntwo"))
        assertTrue(plain.knows(plain.tidy(mobyDick().take(50_000))))
        assertFailsWith<IllegalArgumentException> { plain.idsOf("A") }
        val exact = ContextModel.ofText("line\nline")
        assertEquals("nine\n\nen", exact.tidy("nine\n\nen"))
    }

    @Test
    fun futuresAreLikelyAndDoNotOverlap() {
        val letters = ContextModel.ofText(mobyDick(), ContextModel.PLAIN)
        val futures = letters.futures(letters.idsOf("moby dic"), atLeast = 0.02, longest = 8)
        assertEquals('k', letters.spell(futures.first().symbols).first())
        assertTrue(futures.sumOf { it.chance } <= 1.0 + 1e-9)
        assertTrue(futures.all { it.chance >= 0.02 && it.symbols.size in 1..8 })
        assertEquals(futures.map { it.chance }.sortedDescending(), futures.map { it.chance })
    }

    @Test
    fun askingIsQuick() {
        val letters = ContextModel.ofText(mobyDick(), ContextModel.PLAIN)
        val text = letters.idsOf(letters.tidy(mobyDick().take(3000)))
        repeat(2) { letters.prices(text) }
        val began = System.nanoTime()
        letters.prices(text)
        val each = (System.nanoTime() - began) / 1e3 / text.size
        println("ContextModel: $each µs a question, ${letters.read} letters read")
        // Loose, since other builds may have the processor. A scan of the whole book would take milliseconds.
        assertTrue(each < 2000, "$each µs")
    }
}
