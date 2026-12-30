import afield.math.coding.*

// Learn from all of Moby-Dick but its last pages, then pack those pages into one number and unpack it again.
val book = ContextModel.ofText("", letters = ContextModel.PLAIN).tidy(mobyDick())
val pages = 20_000

fun reader(order: Int) = ContextModel.ofText(book.dropLast(pages), letters = ContextModel.PLAIN, order = order)

val best = reader(5)
val message = best.idsOf(book.takeLast(pages))

// Huffman's code gives each letter a whole number of bits, the same wherever it comes.
val counts = IntArray(best.symbols.size) { 1 }
for (letter in best.idsOf(book.dropLast(pages))) counts[letter]++

val sizes: MutableList<Pair<String, Int>> = ["Huffman" to HuffmanCode(counts).encode(message).size]
for (order in 0..5) {
    val model = if (order == 5) best else reader(order)
    sizes += "$order back" to model.encode(message).size
}

val chart =
    Chart("The last pages of Moby-Dick", xLabel = "how many letters back the model looks", yLabel = "bits a letter")
        .bars("bits", sizes.map { it.first }, sizes.map { it.second.d / pages })
chart.width = 760.0
chart.height = 360.0
showChart(chart, channel = "bits")

val number = best.encode(message)
val back = best.decode(number, pages)
val price = best.price(message)
markdown(
    "back",
    """
    ${"%,d".format(pages)} letters became one number of **${"%,d".format(number.size)} bits**. Their surprise is ${"%,.1f".format(price)}.

    ${if (back.contentEquals(message)) "Unpacked again, **every letter is back**." else "**Something is wrong:** the text that came back is different."}

    > …${best.spell(back.takeLast(118).toIntArray())}""".trimIndent(),
)
