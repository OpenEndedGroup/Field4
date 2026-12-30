@file:afield.runtime.completion.CompletionCategory("Math")

package afield.math.coding

import java.util.zip.GZIPInputStream

/**
 * A model that has read something: it guesses the next symbol from what followed the last few.
 *
 * This is prediction by partial matching (PPM), the family of model Dasher uses. To guess what follows
 * "the whal", find every place in the reading where the same [order] symbols stand and see what came
 * after them. Whatever has never followed is looked for after one symbol fewer, and so on down to no
 * context at all. How much is kept back for the shorter contexts is PPM's method D: with n
 * sightings of d different symbols, a symbol seen c times gets (2c - 1) / 2n, and d / 2n is passed down.
 * A symbol already given a chance is left out of the shorter contexts.
 *
 * The model also learns from the message itself: the last [memory] symbols of what came before are
 * searched just like the reading. Nothing is stored to do it, so the same past always gives the same
 * answer, and taking a word back also takes back what was learned from it.
 *
 * ```kotlin
 * val letters = ContextModel.ofText(mobyDick())
 * letters.spell(letters.babble(200))
 * ```
 *
 * @param symbols the names of the symbols, at most 127 of them
 * @param reading what to learn from: one or more sequences of symbol ids
 * @param order how many symbols back to look, at most 8
 * @param memory how much of the message itself to learn from; 0 for a model that never changes
 */
class ContextModel(
    override val symbols: List<String>,
    reading: List<IntArray>,
    val order: Int = 5,
    val memory: Int = 4096,
) : SymbolModel {
    private val n = symbols.size
    private val ids = symbols.withIndex().associate { it.value to it.index }

    /** How many symbols were read. */
    val read: Int = reading.sumOf { it.size }

    // One number for each place in the reading: the order + 1 symbols that start there, seven bits each,
    // first symbol highest. In order of size they are in alphabetical order, so all the places with the
    // same few symbols are next to each other, sorted by what comes next.
    private val places: LongArray

    init {
        require(n in 1..MOST) { "a ContextModel has between 1 and $MOST symbols, not $n" }
        require(order in 0..8) { "order must be between 0 and 8, not $order" }
        require(ids.size == n) { "two symbols have the same name" }
        places = LongArray(read)
        var k = 0
        for (sequence in reading) for (i in sequence.indices) {
            var key = 0L
            for (j in i..i + order) {
                val digit = if (j < sequence.size) sequence[j] + 1 else 0
                require(digit in 0..n) { "symbol $digit is not one of the $n" }
                key = (key shl BITS) or digit.toLong()
            }
            places[k++] = key
        }
        java.util.Arrays.parallelSort(places)
    }

    /** The id of the symbol called [name], or null if the model has none. */
    fun idOf(name: String): Int? = ids[name]

    /** The ids of [names]. */
    fun idsOf(names: List<String>): IntArray =
        IntArray(names.size) { requireNotNull(ids[names[it]]) { "'${names[it]}' is not one of the symbols" } }

    /** Whether every character of [text] is one of the symbols. */
    fun knows(text: String): Boolean = text.all { it.toString() in ids }

    /** The ids of the letters of [text]. Every one must be a symbol of the model; [tidy] makes sure of it. */
    fun idsOf(text: String): IntArray = idsOf(text.map { it.toString() })

    /**
     * [text] in the letters this model knows: a letter it lacks is tried in lower case, then without
     * its accent, a curly quote as a straight one, a dash as a hyphen, a line end as a space, and is otherwise dropped.
     */
    fun tidy(text: String): String = tidied(text) { it.toString() in ids }

    override fun shares(before: IntArray, count: Int): IntArray {
        val deepest = minOf(order, count)
        // own[k * n + s]: how often s has followed the last k symbols in the message so far.
        val own = IntArray((deepest + 1) * n)
        for (j in maxOf(0, count - memory) until count) {
            val s = before[j]
            var k = 0
            own[s]++
            while (k < deepest && j - 1 - k >= 0 && before[j - 1 - k] == before[count - 1 - k]) {
                k++
                own[k * n + s]++
            }
        }
        val chances = DoubleArray(n)
        val done = BooleanArray(n)
        val seen = IntArray(n)
        var left = 1.0
        for (k in deepest downTo 0) {
            System.arraycopy(own, k * n, seen, 0, n)
            follow(before, count, k, seen)
            var sightings = 0
            var different = 0
            for (s in 0 until n) if (!done[s] && seen[s] > 0) {
                sightings += seen[s]
                different++
            }
            if (sightings == 0) continue
            val each = left / (2.0 * sightings)
            for (s in 0 until n) if (!done[s] && seen[s] > 0) {
                chances[s] = (2 * seen[s] - 1) * each
                done[s] = true
            }
            left *= different / (2.0 * sightings)
        }
        // What is left over is shared by the symbols that have never been seen, or by all if there are none.
        val unseen = done.count { !it }
        if (unseen > 0) for (s in 0 until n) if (!done[s]) chances[s] = left / unseen
        return wholeShares(chances)
    }

    /** Add to [seen] what followed the last [k] symbols in the reading. */
    private fun follow(before: IntArray, count: Int, k: Int, seen: IntArray) {
        var context = 0L
        for (j in count - k until count) context = (context shl BITS) or (before[j] + 1).toLong()
        val below = BITS * (order - k) // the bits after the next symbol
        val start = context shl BITS // the context, then symbol 0: the end of a reading
        var at = lowest((start + 1) shl below, 0)
        val end = lowest((start + (1L shl BITS)) shl below, at)
        while (at < end) {
            val symbol = places[at] ushr below
            val next = lowest((symbol + 1) shl below, at)
            seen[(symbol and MASK).toInt() - 1] += next - at
            at = next
        }
    }

    /** The first place from [from] on whose number is at least [key], stepping out and then halving. */
    private fun lowest(key: Long, from: Int): Int {
        // Seven bits for each of nine symbols fill 63 bits, and one more than the last of them is negative.
        if (key < 0) return places.size
        var step = 1
        var lo = from
        while (lo + step <= places.size && places[lo + step - 1] < key) {
            lo += step
            step *= 2
        }
        var hi = minOf(lo + step - 1, places.size)
        while (lo < hi) {
            val middle = (lo + hi) ushr 1
            if (places[middle] < key) lo = middle + 1 else hi = middle
        }
        return lo
    }

    companion object {
        private const val BITS = 7
        private const val MASK = (1L shl BITS) - 1

        /** The most symbols a [ContextModel] can have. */
        const val MOST: Int = 127

        /** The letters a text is written in when nothing but the words matter: a to z, a few marks, and a space last. */
        const val PLAIN: String = "abcdefghijklmnopqrstuvwxyz'\",.;:!?- "

        /**
         * A model of the letters of [text].
         *
         * [letters] is the alphabet, in the order the letters are stacked along the line. Leave it out for
         * every character the text uses, in the computer's order. With an alphabet such as [PLAIN] the text is
         * first put into those letters, as [tidy] does.
         */
        fun ofText(text: String, letters: String? = null, order: Int = 5, memory: Int = 4096): ContextModel {
            require(text.isNotEmpty() || letters != null) { "there is nothing to read" }
            val alphabet = letters ?: text.toSet().sorted().joinToString("")
            require(alphabet.length <= MOST) { "${alphabet.length} different characters are too many; name the ones to keep with `letters`" }
            val known = alphabet.withIndex().associate { it.value to it.index }
            val clean = if (letters == null) text else tidied(text) { it in known }
            val ids = IntArray(clean.length) { known.getValue(clean[it]) }
            return ContextModel(alphabet.map { it.toString() }, listOf(ids), order, memory)
        }
    }
}

private fun tidied(text: String, known: (Char) -> Boolean): String = buildString {
    for (c in text) {
        val plain = when (c) {
            '‘', '’', '`' -> "'"
            '“', '”' -> "\""
            '—', '–' -> "-"
            '…' -> "..."
            '\n', '\r', '\t' -> " "
            'æ' -> "ae"
            'œ' -> "oe"
            else -> java.text.Normalizer.normalize(c.toString(), java.text.Normalizer.Form.NFD).filter { it.code < 128 }
        }
        val keep = listOf(c.toString(), c.lowercase(), plain, plain.lowercase()).firstOrNull { it.isNotEmpty() && it.all(known) } ?: continue
        // A run of line ends and spaces is one space, unless the model knows about line ends.
        if (keep == " " && c != ' ' && endsWith(' ')) continue
        append(keep)
    }
}

/**
 * The whole of Herman Melville's *Moby-Dick* (1851), one paragraph a line, from Project Gutenberg's
 * book 2701: 1.19 million letters to train a [ContextModel] on.
 */
fun mobyDick(): String = mobyDick

private val mobyDick: String by lazy {
    val book = requireNotNull(ContextModel::class.java.getResourceAsStream("/afield/coding/moby_dick.txt.gz")) { "moby_dick.txt.gz is missing" }
    GZIPInputStream(book).use { it.readBytes().decodeToString() }
}
