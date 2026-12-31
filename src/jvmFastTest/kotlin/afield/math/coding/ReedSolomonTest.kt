package afield.math.coding

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReedSolomonTest {
    // ---- the numbers ----

    /** Every law of arithmetic that the page relies on, over every pair and every triple of the field's numbers. */
    private fun lawsOf(f: GaloisField) {
        val all = 0 until f.size
        for (a in all) {
            assertEquals(a, f.plus(a, 0))
            assertEquals(0, f.plus(a, a), "$a is its own negative")
            assertEquals(a, f.times(a, 1))
            assertEquals(0, f.times(a, 0))
            for (b in all) {
                val product = f.times(a, b)
                assertTrue(product in all && f.plus(a, b) in all)
                assertEquals(f.multiplySlowly(a, b), product, "$a times $b")
                assertEquals(product, f.times(b, a))
                assertEquals(f.plus(a, b), f.plus(b, a))
                if (b != 0) {
                    assertEquals(a, f.over(product, b))
                    assertEquals(a, f.times(f.over(a, b), b))
                }
                for (c in all) {
                    check(f.times(product, c) == f.times(a, f.times(b, c))) { "($a $b) $c" }
                    check(f.times(a, f.plus(b, c)) == f.plus(product, f.times(a, c))) { "$a ($b + $c)" }
                    check(f.plus(f.plus(a, b), c) == f.plus(a, f.plus(b, c)))
                }
            }
        }
        for (a in 1 until f.size) {
            // Multiplying by a moves every number to a place of its own.
            assertEquals(f.size, all.map { f.times(a, it) }.toSet().size)
            assertEquals(1, f.power(a, f.size - 1))
            assertEquals(f.over(1, a), f.power(a, -1))
            assertEquals(a, f.exp(f.log(a)))
            assertEquals(0, (f.size - 1) % f.powersOf(a).size)
        }
        assertEquals((1 until f.size).toSet(), f.powersOf(f.generator).toSet())
    }

    @Test
    fun bytesFollowEveryLawOfArithmetic() = lawsOf(GF256)

    @Test
    fun soDoTheSixteenNumbersAndTheFieldThatAesUses() {
        lawsOf(GF16)
        lawsOf(GaloisField(8, polynomial = 0x11B, generator = 3))
    }

    @Test
    fun aPolynomialThatMakesNoFieldIsRefused() {
        assertFailsWith<IllegalArgumentException> { GaloisField(8, 0x11B) } // a field, but 2 does not reach all of it
        assertFailsWith<IllegalArgumentException> { GaloisField(8, 0x100) }
        assertFailsWith<IllegalArgumentException> { GaloisField(8, 0x1D) }
        assertFailsWith<ArithmeticException> { GF256.over(7, 0) }
        assertFailsWith<ArithmeticException> { GF256.log(0) }
    }

    @Test
    fun ordinaryMultiplicationOfBytesCannotBeUndone() {
        // What the page says about it: times 2, and two different bytes land on the same one.
        assertEquals(128, (0..255).map { it * 2 and 255 }.toSet().size)
        assertEquals(49, GF256.times(87, 131))
        assertEquals(87, GF256.over(49, 131))
    }

    @Test
    fun aPictureTimesAConstantComesBackExactly() {
        val picture = Random(1).nextBytes(100_000)
        for (by in 1..255) assertContentEquals(picture, GF256.times(GF256.times(picture, by), GF256.over(1, by)), "times $by")
        // Doubled 255 times it is home again, and not before.
        var bytes = picture
        for (k in 1..255) {
            bytes = GF256.times(bytes, 2)
            assertEquals(k == 255, bytes.contentEquals(picture), "doubled $k times")
        }
    }

    @Test
    fun enoughPointsSettleAPolynomial() {
        val random = Random(2)
        for (f in listOf(GF16, GF256)) repeat(300) {
            val k = random.nextInt(1, 9)
            val coefficients = IntArray(k) { random.nextInt(f.size) }
            val points = (0 until f.size).shuffled(random).take(k).associateWith { f.evaluate(coefficients, it) }
            for (x in 0 until f.size) assertEquals(f.evaluate(coefficients, x), f.through(points, x))
        }
    }

    // ---- the code ----

    private fun hurt(word: IntArray, at: List<Int>, field: GaloisField, random: Random) =
        word.copyOf().also { for (i in at) it[i] = it[i] xor random.nextInt(1, field.size) }

    @Test
    fun everyAmountOfDamageUpToTheLimitIsMended() {
        val random = Random(3)
        for ((field, spares, first) in listOf(
            Triple(GF256, 1, 1), Triple(GF256, 2, 1), Triple(GF256, 7, 0), Triple(GF256, 16, 1), Triple(GF256, 75, 1), Triple(GF256, 32, 112),
            Triple(GF16, 4, 1), Triple(GF16, 9, 0), Triple(GaloisField(8, 0x11B, 3), 10, 1),
        )) {
            val code = ReedSolomon(spares, field, first)
            // Every way of splitting the spares between holes, one each, and mistakes, two each.
            for (mistakes in 0..spares / 2) for (holes in 0..spares - 2 * mistakes) repeat(if (spares > 20) 1 else 20) {
                val longest = code.longest - spares
                val message = IntArray(if (random.nextBoolean()) longest else random.nextInt(1, longest + 1)) { random.nextInt(field.size) }
                val word = code.encode(message)
                if (holes + mistakes > word.size) return@repeat
                assertTrue(code.fits(word))
                val places = word.indices.shuffled(random).take(holes + mistakes)
                val hurt = hurt(word, places, field, random)
                val mended = assertNotNull(code.mend(hurt, places.take(holes).toIntArray()), "$code: $holes holes and $mistakes mistakes in ${word.size}")
                assertContentEquals(word, mended.word)
                assertContentEquals(message, mended.word.copyOf(message.size))
                assertEquals(places.sorted(), mended.changed)
            }
        }
    }

    @Test
    fun oneHoleTooManyIsAlwaysRefused() {
        val random = Random(4)
        for (spares in listOf(1, 4, 32, 75)) {
            val code = ReedSolomon(spares)
            val word = code.encode(IntArray(255 - spares) { random.nextInt(256) })
            for (extra in 1..5) assertNull(code.mend(word, word.indices.shuffled(random).take(spares + extra).toIntArray()))
        }
    }

    @Test
    fun aHoleThatHappensToBeRightCostsNothingButItsSpare() {
        val code = ReedSolomon(8)
        val word = code.encode(IntArray(40) { it })
        assertEquals(emptyList(), code.mend(word, intArrayOf(1, 2, 3, 4, 5, 6, 7, 8))!!.changed)
        assertContentEquals(word, code.mend(word)!!.word)
        assertContentEquals(word, code.mend(word, intArrayOf(3, 3, 3, 3, 3, 3, 3, 3, 3))!!.word)
    }

    @Test
    fun aFullWordIsOnePolynomialAtDifferentPlaces() {
        val random = Random(5)
        for ((field, spares) in listOf(GF16 to 4, GF16 to 11, GF256 to 245, GF256 to 252)) repeat(20) {
            val code = ReedSolomon(spares, field)
            val message = IntArray(code.longest - spares) { random.nextInt(field.size) }
            val word = code.encode(message)
            val points = word.indices.associate { field.exp(word.size - 1 - it) to word[it] }
            assertEquals(word.size, points.size, "the places are all different")
            // Any as many of them as the message is long give all the rest.
            val some = points.entries.shuffled(random).take(message.size).associate { it.key to it.value }
            for ((x, y) in points) assertEquals(y, field.through(some, x))
        }
    }

    /** How often a decoder that is not told where the damage is gives the wrong message, past its limit. */
    private fun fooled(spares: Int, length: Int, mistakes: Int, times: Int, seed: Int): Pair<Int, Int> {
        val random = Random(seed)
        val code = ReedSolomon(spares)
        var wrong = 0
        var refused = 0
        repeat(times) {
            val word = code.encode(IntArray(length - spares) { random.nextInt(256) })
            val mended = code.mend(hurt(word, word.indices.shuffled(random).take(mistakes), GF256, random))
            if (mended == null) refused++
            else {
                // Past the limit it can never be right, and what it gives is always a good word.
                assertTrue(!mended.word.contentEquals(word) && code.fits(mended.word))
                assertTrue(mended.changed.size <= spares / 2)
                wrong++
            }
        }
        return wrong to refused
    }

    @Test
    fun pastTheLimitFewSparesAreOftenFooledAndManyAlmostNever() {
        val counts = listOf(2, 4, 6, 8).associateWith { spares ->
            fooled(spares, 255, spares / 2 + 1, 20_000, spares).first
        }
        println("wrong answers in 20,000 words of 255 with one mistake too many: $counts")
        // About one in t!, for t mistakes that can be mended: 1, 2, 6 and 24.
        assertTrue(counts[2]!! in 18_500..20_000, "$counts")
        assertTrue(counts[4]!! in 8_500..11_000, "$counts")
        assertTrue(counts[6]!! in 2_600..3_800, "$counts")
        assertTrue(counts[8]!! in 500..1_100, "$counts")
        val many = fooled(32, 255, 17, 20_000, 9)
        println("with 32 spares: $many")
        assertEquals(0, many.first)
        // Nonsense in a short word is found out much more often than in a long one.
        println("2 spares, 12 long: ${fooled(2, 12, 2, 20_000, 10)}, 4 spares, 12 long: ${fooled(4, 12, 3, 20_000, 11)}")
    }

    // ---- many words ----

    @Test
    fun aLongScratchIsManySmallHoles() {
        val random = Random(6)
        val spread = Interleaved(ReedSolomon(32), words = 40)
        val data = random.nextBytes(spread.room - 17)
        val safe = spread.protect(data)
        assertEquals(40 * 255, safe.size)
        assertContentEquals(data, safe.copyOf(data.size))
        // 32 holes in each of 40 words is a scratch of 1,280 bytes, wherever it is.
        for (from in listOf(0, 777, safe.size - 1280)) {
            val holes = BooleanArray(safe.size) { it in from until from + 1280 }
            val hurt = safe.copyOf().also { for (i in from until from + 1280) it[i] = random.nextInt().toByte() }
            val repair = spread.mend(hurt, holes)
            assertContentEquals(safe, repair.bytes)
            assertEquals(0, repair.lostWords)
            assertEquals(32, repair.worst)
            assertTrue(repair.lost.none { it })
            // Nobody says where it is: half as long.
            val half = safe.copyOf().also { for (i in from until from + 640) it[i] = (it[i] + 1).toByte() }
            assertContentEquals(safe, spread.mend(half).bytes)
        }
        // One byte longer, and one word is past mending. The others are not.
        val holes = BooleanArray(safe.size) { it in 500 until 500 + 1281 }
        val hurt = safe.copyOf().also { for (i in holes.indices) if (holes[i]) it[i] = 0 }
        val repair = spread.mend(hurt, holes)
        assertEquals(1, repair.lostWords)
        assertEquals(33, repair.worst)
        assertEquals(33, repair.lost.count { it })
        for (i in safe.indices) if (!repair.lost[i]) assertEquals(safe[i], repair.bytes[i])
        assertFailsWith<IllegalArgumentException> { spread.protect(ByteArray(spread.room + 1)) }
    }

    @Test
    fun aPhotographMendsWhileYouDraw() {
        // 255 tiles of 40 by 24 pixels, a fifth of them covered: what one move of the mouse asks for.
        val spread = Interleaved(ReedSolomon(75), words = 40 * 24 * 3)
        val random = Random(7)
        val safe = spread.protect(random.nextBytes(spread.room))
        val holes = BooleanArray(safe.size) { it < safe.size / 5 }
        val hurt = safe.copyOf().also { it.fill(0, 0, safe.size / 5) }
        repeat(5) { spread.mend(hurt, holes) }
        val times = List(9) {
            val t = System.nanoTime()
            assertContentEquals(safe, spread.mend(hurt, holes).bytes)
            (System.nanoTime() - t) / 1e6
        }.sorted()
        println("mending ${safe.size} bytes with a fifth of them gone: ${times[4].toInt()} ms (middle of 9)")
        assertTrue(times[4] < 2_000, "$times")
    }
}
