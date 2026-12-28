// A transformer small enough to read. Every number in it is a Float, 32 bits, as in the real thing.

// One number of a matrix: take channel `from`, multiply it by `weight`, add it to channel `to`.
class Wire(val from: Int, val to: Int, val weight: Float)

// A matrix, written as the numbers in it that are not zero.
class Weights(val wires: List<Wire>) {
    fun times(x: FloatArray, size: Int): FloatArray {
        val out = FloatArray(size)
        for (w in wires) out[w.to] += x[w.from] * w.weight
        return out
    }
}

// A run of channels in the stream, with a name in the code of whoever made it.
class Lane(val at: Int, val width: Int = 1) {
    operator fun get(i: Int) = at + i

    // A single number, from channel i of this lane.
    fun wire(i: Int, to: Int, weight: Number) = [Wire(at + i, to, weight.toFloat())]

    // One number copied along the lane: channel i of this one feeds channel i of the other.
    fun into(other: Lane, weight: Number, skip: Int = 0) =
        (skip until width).map { Wire(at + it, other.at + it, weight.toFloat()) }
}

// A layer is made of parts. All of them read the same stream, and what they return is added to it.
interface Part {
    fun read(stream: List<FloatArray>): List<FloatArray>
}

object Sums {
    fun dot(a: FloatArray, b: FloatArray) = a.indices.fold(0f) { sum, i -> sum + a[i] * b[i] }

    // Any row of scores becomes shares that add up to 1. A score that is one higher gets e times the share.
    fun softmax(scores: FloatArray): FloatArray {
        val top = scores.max()
        val raised = FloatArray(scores.size) { exp(scores[it] - top) }
        val total = raised.sum()
        return FloatArray(scores.size) { raised[it] / total }
    }
}

// Attention. Each token asks a question; every token up to it holds a key and has something to say.
class Head(val query: Weights, val key: Weights, val value: Weights) : Part {
    private val keys = (query.wires + key.wires).maxOf { it.to } + 1

    fun scores(stream: List<FloatArray>): List<FloatArray> {
        val asked = stream.map { query.times(it, keys) }
        val held = stream.map { key.times(it, keys) }
        return stream.indices.map { i -> FloatArray(i + 1) { j -> Sums.dot(asked[i], held[j]) } }
    }

    fun attention(stream: List<FloatArray>) = scores(stream).map { Sums.softmax(it) }

    override fun read(stream: List<FloatArray>): List<FloatArray> {
        val said = stream.map { value.times(it, it.size) }
        return attention(stream).map { row ->
            FloatArray(stream[0].size) { c -> row.indices.fold(0f) { sum, j -> sum + row[j] * said[j][c] } }
        }
    }
}

// Neurons. Each adds up what it reads, stays silent if that is below zero, and writes the rest.
class Neurons(val reads: Weights, val writes: Weights) : Part {
    private val count = reads.wires.maxOf { it.to } + 1

    override fun read(stream: List<FloatArray>) = stream.map { x ->
        val fired = reads.times(x, count)
        for (n in fired.indices) fired[n] = max(fired[n], 0f)
        writes.times(fired, x.size)
    }
}

class Transformer(
    val width: Int, // channels in the stream
    val tokens: Weights, // what each token puts in the stream
    val places: Weights, // what each position puts in the stream
    val layers: List<List<Part>>,
    val unembed: Weights, // from the stream to one score for each possible next token
) {
    private val inputs = tokens.wires.maxOf { it.from } + 1
    private val longest = (places.wires.maxOfOrNull { it.from } ?: 0) + 1
    private val outputs = unembed.wires.maxOf { it.to } + 1

    // The stream as it leaves each layer, starting with the embeddings: stream[layer][token][channel].
    fun streams(text: List<Int>): List<List<FloatArray>> {
        var stream = text.mapIndexed { i, token ->
            val word = tokens.times(oneHot(token, inputs), width)
            if (places.wires.isEmpty()) word else add(word, places.times(oneHot(i, longest), width))
        }
        return [stream] +
            layers.map { parts ->
                val added = parts.map { it.read(stream) }
                stream = stream.mapIndexed { i, x -> added.fold(x) { sum, more -> add(sum, more[i]) } }
                stream
            }
    }

    // For each token, how likely every token is to come next.
    fun predict(text: List<Int>) = streams(text).last().map { Sums.softmax(unembed.times(it, outputs)) }

    // How many numbers somebody had to write.
    val numbers: Int
        get() =
            tokens.wires.size +
                places.wires.size +
                unembed.wires.size +
                layers.flatten().sumOf {
                    when (it) {
                        is Head -> it.query.wires.size + it.key.wires.size + it.value.wires.size
                        is Neurons -> it.reads.wires.size + it.writes.wires.size
                        else -> 0
                    }
                }

    private fun oneHot(i: Int, size: Int) = FloatArray(size).also { it[i] = 1f }

    private fun add(a: FloatArray, b: FloatArray) = FloatArray(a.size) { a[it] + b[it] }
}
