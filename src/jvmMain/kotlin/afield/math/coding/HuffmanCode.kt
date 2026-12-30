@file:afield.runtime.completion.CompletionCategory("Math")

package afield.math.coding

import java.util.PriorityQueue

/**
 * David Huffman's code (1952): a row of bits of its own for every symbol, short for the common ones.
 *
 * No code that gives each symbol a whole number of bits is shorter on average. That is also its
 * limit: a symbol that is nearly certain still costs a whole bit, where [encode] charges a fraction.
 *
 * @param counts how often each symbol turns up; one with 0 gets no code
 */
class HuffmanCode(counts: IntArray) {
    /** The bits for each symbol, as `0` and `1`; empty for a symbol that never turns up. */
    val codes: List<String>

    init {
        class Node(val count: Long, val order: Int, val symbol: Int, val left: Node? = null, val right: Node? = null)
        val queue = PriorityQueue(compareBy<Node>({ it.count }, { it.order }))
        var order = 0
        for (s in counts.indices) if (counts[s] > 0) queue += Node(counts[s].toLong(), order++, s)
        require(queue.isNotEmpty()) { "every count is 0" }
        val found = Array(counts.size) { "" }
        if (queue.size == 1) found[queue.peek().symbol] = "0"
        else {
            while (queue.size > 1) {
                val a = queue.remove()
                val b = queue.remove()
                queue += Node(a.count + b.count, order++, -1, a, b)
            }
            fun walk(node: Node, path: String) {
                if (node.left == null) found[node.symbol] = path
                else {
                    walk(node.left, path + "0")
                    walk(node.right!!, path + "1")
                }
            }
            walk(queue.remove(), "")
        }
        codes = found.toList()
    }

    /** How many bits [message] takes. */
    fun size(message: IntArray): Long = message.sumOf { codes[it].length.toLong() }

    /** [message] as bits. */
    fun encode(message: IntArray): BitString {
        val out = BitWriter()
        for (s in message) {
            require(codes[s].isNotEmpty()) { "symbol $s has no code" }
            for (bit in codes[s]) out.put(bit - '0')
        }
        return out.done()
    }

    /** The message in [bits]. */
    fun decode(bits: BitString): IntArray {
        val symbols = codes.withIndex().filter { it.value.isNotEmpty() }.associate { it.value to it.index }
        val message = ArrayList<Int>()
        val read = StringBuilder()
        for (i in 0 until bits.size) {
            read.append(bits[i])
            symbols[read.toString()]?.let {
                message += it
                read.clear()
            }
        }
        require(read.isEmpty()) { "the bits stop in the middle of a symbol" }
        return message.toIntArray()
    }
}
