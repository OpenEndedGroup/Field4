import kotlin.random.Random

// Is each circuit right? Try it on text and numbers nobody chose, against the answer worked out another way.
val dice = Random(7)
fun sums(model: Transformer, text: List<Int>) =
    check(model.predict(text).all { abs(it.sum() - 1f) < 1e-4 }) { "chances that do not add up to 1" }

// Copying: a made-up word, some filler, and the word again.
val copy = Circuits.copying()
var copied = 0
repeat(300) {
    fun word(n: Int) = String(CharArray(n) { "abcdefghijklmnopqrstuvwxyz".random(dice) })
    val name = word(9)
    val text = Circuits.letters(word(dice.nextInt(30)) + " " + name + " " + word(dice.nextInt(30)) + " " + name)
    val chances = copy.predict(text.dropLast(1))
    sums(copy, text)
    // What a search through the text says: the best match counts 4, 2 and 1 for the last three letters.
    for (i in 3 until text.size - 1) {
        val scores =
            (3..i).associateWith { j -> (0..2).sumOf { k -> if (text[j - 1 - k] == text[i - k]) 4 shr k else 0 } }
        val top = scores.values.max()
        val bets = scores.filter { it.value == top }.keys.map { text[it] }.toSet()
        val best = chances[i].indices.maxBy { chances[i][it] }
        if (top >= 6 && bets.size == 1) check(best == bets.first()) { "bet on the wrong letter" }
        if (top < 5) check(best == 1) { "bet on a poor match" }
        if (i >= text.size - 8 && bets.size == 1) check(best == text[i + 1]) { "missed the name" }
        copied++
    }
}

// Counting: every length up to 64.
val count = Circuits.counting()
val page = Circuits.letters(String(CharArray(64) { "etaoin".random(dice) }))
count.predict(page).forEachIndexed { n, chances ->
    check(chances.indices.maxBy { chances[it] } == n && chances[n] > 0.999f)
}
sums(count, page)

// Adding: random pairs, and what is left of a sum without one of the dials.
val add = Circuits.adding()
repeat(500) {
    val a = dice.nextInt(501)
    val b = dice.nextInt(501)
    val chances = add.predict([a, Circuits.PLUS, b, Circuits.EQUALS]).last()
    check(chances.indices.maxBy { chances[it] } == a + b && chances[a + b] > 0.999f)
}
sums(add, [500, Circuits.PLUS, 500, Circuits.EQUALS])

// Erasing: what survives is the number rounded to the last place the huge one can hold.
repeat(2000) {
    val x = (dice.nextInt(1 shl 20) / 1024f)
    val power = dice.nextInt(11, 128)
    val left = Circuits.erasing(x, power).streams([0]).last()[0][1]
    val step = 2.0.pow(power - 23)
    check(left.toDouble() == Math.rint(x / step) * step) { "$x through 2^$power left $left" }
}
markdown(
    "**All right:** $copied bets on 300 made-up pages, 65 counts, 500 sums and 2,000 erasures.\n\n" +
        "Numbers written by hand: ${copy.numbers} to copy, ${count.numbers} to count, ${add.numbers} to add.",
)
