@file:afield.runtime.completion.CompletionCategory("Math")

package afield.math.coding

import kotlin.math.log2
import kotlin.random.Random

/**
 * Models that say how likely each next symbol is, in whole numbers.
 *
 * A [SymbolModel] is given what came before and hands back a share for every symbol it knows. The
 * shares are whole numbers that add up to [WHOLE], so an encoder, a decoder and a picture all cut the
 * line at exactly the same places. [encode], [decode], [interval] and [read] work with any model.
 */

internal const val WHOLE_BITS = 16

/** What the shares of every [SymbolModel] add up to: 65536. */
const val WHOLE: Int = 1 shl WHOLE_BITS

/** Something that says how likely each next symbol is, given the ones before it. */
interface SymbolModel {
    /** The name of each symbol: a letter, a note, a turn of the pen. A symbol's id is its place in this list. */
    val symbols: List<String>

    /**
     * The share of each symbol after the first [count] ids of [before]. Every share is at least 1 and
     * they add up to [WHOLE]. The same past must always give the same shares, or nothing can be decoded.
     */
    fun shares(before: IntArray, count: Int = before.size): IntArray
}

/** The chance of [symbol] coming after [before]. */
fun SymbolModel.chance(before: IntArray, symbol: Int): Double = shares(before)[symbol].toDouble() / WHOLE

/** What [message] costs in bits: the sum of -log2 of each symbol's chance, given the ones before it. */
fun SymbolModel.price(message: IntArray): Double = prices(message).sum()

/** What each symbol of [message] costs in bits. */
fun SymbolModel.prices(message: IntArray): DoubleArray =
    DoubleArray(message.size) { WHOLE_BITS - log2(shares(message, it)[message[it]].toDouble()) }

/** The names of [message]'s symbols joined up: the text, when the symbols are letters. */
fun SymbolModel.spell(message: IntArray): String = message.joinToString("") { symbols[it] }

/**
 * [count] symbols drawn from the model by [random], each with the chance the model gives it: what the
 * model has learned, said back. This is a decoder reading random bits.
 */
fun SymbolModel.babble(count: Int, random: Random = Random, after: IntArray = IntArray(0)): IntArray {
    val said = after.copyOf(after.size + count)
    for (i in after.size until said.size) {
        said[i] = symbolAt(shares(said, i), random.nextInt(WHOLE))
    }
    return said.copyOfRange(after.size, said.size)
}

/** One way of going on, and how likely it is. */
class Future(
    /** The symbols that come next. */
    val symbols: IntArray,
    /** The chance of all of them coming, one after another. */
    val chance: Double,
)

/**
 * Every way of going on from [before] that is likelier than [atLeast], at most [longest] symbols
 * ahead, the likeliest first. A future's own beginnings are not listed separately: only the ones
 * that go no further.
 */
fun SymbolModel.futures(before: IntArray, atLeast: Double = 0.01, longest: Int = 24): List<Future> {
    val found = ArrayList<Future>()
    fun follow(path: IntArray, chance: Double) {
        var further = false
        if (path.size - before.size < longest) {
            val shares = shares(path)
            for (s in shares.indices) {
                val next = chance * shares[s] / WHOLE
                if (next < atLeast) continue
                further = true
                follow(path + s, next)
            }
        }
        if (!further && path.size > before.size) found += Future(path.copyOfRange(before.size, path.size), chance)
    }
    follow(before, 1.0)
    return found.sortedByDescending { it.chance }
}

/**
 * This model with every symbol's chance raised a little: [amount] is added to each, and the whole is
 * scaled back to one. Dasher does this, with 0.002, so that no letter is too small to steer into.
 */
fun SymbolModel.withFloor(amount: Double = 0.002): SymbolModel = Floored(this, amount)

private class Floored(val model: SymbolModel, val amount: Double) : SymbolModel {
    override val symbols get() = model.symbols

    override fun shares(before: IntArray, count: Int): IntArray {
        val shares = model.shares(before, count)
        return wholeShares(DoubleArray(shares.size) { shares[it].toDouble() / WHOLE + amount })
    }
}

/** Which symbol's share the point [at] of 0 until [WHOLE] falls in. */
internal fun symbolAt(shares: IntArray, at: Int): Int {
    var end = 0
    for (s in shares.indices) {
        end += shares[s]
        if (at < end) return s
    }
    error("the shares add up to $end, not $WHOLE")
}

/**
 * [weights] as whole shares of [WHOLE] in the same proportions. Each gets at least 1, however small it
 * was, so any message can be written.
 */
fun wholeShares(weights: DoubleArray): IntArray {
    val n = weights.size
    require(n in 1..WHOLE / 2) { "a model needs between 1 and ${WHOLE / 2} symbols" }
    var total = 0.0
    for (w in weights) {
        require(w >= 0 && w.isFinite()) { "a chance must be a number, 0 or more" }
        total += w
    }
    val spare = WHOLE - n
    val shares = IntArray(n) { 1 + if (total > 0) (weights[it] / total * spare).toInt() else spare / n }
    // What rounding down left over goes to the likeliest symbol.
    var largest = 0
    for (i in 1 until n) if (shares[i] > shares[largest]) largest = i
    shares[largest] += WHOLE - shares.sum()
    return shares
}
