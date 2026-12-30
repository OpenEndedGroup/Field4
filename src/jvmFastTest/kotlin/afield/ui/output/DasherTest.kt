package afield.ui.output

import afield.math.coding.ContextModel
import afield.math.coding.SymbolModel
import afield.math.coding.WHOLE
import afield.math.coding.withFloor
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The half of Dasher that runs in the box: what it answers the view, and whom it listens to. */
class DasherTest {
    private val letters = ContextModel.ofText("the cat sat on the mat. the hat is that. ".repeat(20), letters = ContextModel.PLAIN)

    private fun dasher(model: SymbolModel = letters) = Dasher(model, floor = 0.002, speed = 1.0)

    private fun Dasher.hear(from: String, text: String, now: Long, byHand: Boolean = false) =
        heard(from, byHand, start + now, letters.idsOf(text), bits = 1.0, rate = 60.0, slowest = 17.0)

    /** The clock Dasher is given counts milliseconds since 1970, so nobody has spoken just before the first call. */
    private val start = 1_800_000_000_000L

    @Test
    fun opensEveryBoxThatIsHighEnoughAndNoOther() {
        val base = letters.idsOf("the ")
        val path = letters.idsOf("c")
        val model = letters.withFloor(0.002)
        val expected = HashMap<List<Int>, List<Int>>()
        fun walk(way: List<Int>, high: Double) {
            val shares = model.shares(base + path + way.toIntArray())
            expected[way] = shares.toList()
            for (s in shares.indices) (high * shares[s] / WHOLE).let { if (it >= 5.0) walk(way + s, it) }
        }
        walk(emptyList(), 300.0)
        val opened = dasher().open(base, path, high = 300.0, low = 5.0)
        assertTrue(opened.size in 2 until 160, "${opened.size} boxes")
        assertEquals(expected, opened.associate { (way, shares) -> way.toList() to shares.toList() })
        // The view fills a box before it looks for one inside it.
        val seen = HashSet<List<Int>>()
        for ((way, _) in opened) {
            assertTrue(way.isEmpty() || way.toList().dropLast(1) in seen)
            seen += way.toList()
        }
    }

    @Test
    fun anAnswerIsNeverLongHoweverCloseTheViewIs() {
        assertEquals(160, dasher().open(IntArray(0), IntArray(0), high = 1e9, low = 5.0).size)
    }

    @Test
    fun noLetterIsTooSmallToSteerInto() {
        val shares = dasher().open(letters.idsOf("the ca"), IntArray(0), high = 6.0, low = 5.0).first().second
        assertEquals(WHOLE, shares.sum())
        assertTrue(shares.min() >= 0.0018 * WHOLE, "${shares.min()}")
    }

    @Test
    fun hearsLettersComeAndGo() {
        val dasher = dasher()
        assertTrue(dasher.hear("a", "the", 0))
        assertEquals("the", dasher.text)
        assertFalse(dasher.hear("a", "the", 100), "nothing changed")
        assertTrue(dasher.hear("a", "th", 200))
        assertEquals("th", dasher.text)
    }

    @Test
    fun listensToTheHandWhenTwoPagesShowOnePanel() {
        val dasher = dasher()
        assertTrue(dasher.hear("talk", "the", 0))
        assertFalse(dasher.hear("document", "a", 100), "the first to speak is listened to")
        assertTrue(dasher.hear("document", "a", 200, byHand = true), "until somebody takes hold of the other")
        assertFalse(dasher.hear("talk", "the", 300))
        assertFalse(dasher.hear("talk", "the", 400, byHand = true), "one hand does not interrupt another")
        assertEquals("a", dasher.text)
        assertTrue(dasher.hear("talk", "the", 2000), "one that has fallen silent gives way")
        assertEquals("the", dasher.text)
    }

    @Test
    fun writingReplacesFollowing() {
        val dasher = dasher()
        dasher.follow("The CAT")
        assertContentEquals(letters.idsOf("the cat"), dasher.follow)
        assertContentEquals(IntArray(0), dasher.place, "it sets off from the start")
        val before = dasher.command
        dasher.write("sat")
        assertNull(dasher.follow)
        assertContentEquals(letters.idsOf("sat"), dasher.place)
        assertNotEquals(before, dasher.command, "the view does only what it has not been told before")
        assertFailsWith<IllegalArgumentException> { dasher.write(intArrayOf(letters.symbols.size)) }
    }

    @Test
    fun aNewModelTellsTheViewToCutTheBoxesAgain() {
        val dasher = dasher()
        val before = dasher.version
        dasher.model = ContextModel.ofText("zebra zebra zebra", letters = ContextModel.PLAIN)
        assertNotEquals(before, dasher.version)
        val z = letters.idsOf("z").single()
        val shares = dasher.open(IntArray(0), IntArray(0), high = 6.0, low = 5.0).first().second
        assertTrue(shares[z] > WHOLE / 10, "the new one has read little but zebra: ${shares[z]}")
        assertFailsWith<IllegalArgumentException> { dasher.model = ContextModel.ofText("ab", letters = "ab") }
    }
}
