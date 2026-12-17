import kotlin.random.Random

// "Stairs mutating", Jon Sneyers, 2025.
val parent =
    """
    Bitdepth 8
    RCT 13

    if W+N-NW > 255
      - W -259
      - AvgW+NW 1""".trimIndent()

fun mutate(tree: String, random: Random): String {
    val lines = tree.lines().toMutableList()
    // Only tests and leaves carry numbers worth changing; headers stay as they are.
    val numbered =
        lines.indices.filter { i ->
            val t = lines[i].trim()
            (t.startsWith("if ") || t.startsWith("- ")) && t.substringAfterLast(' ').toIntOrNull() != null
        }
    for (i in numbered.shuffled(random).take(2)) {
        val n = lines[i].trim().substringAfterLast(' ').toInt()
        val nudge = if (lines[i].trim().startsWith("- ")) random.nextInt(1, 3) else abs(n) / 4 + 1
        val sign = if (random.nextBoolean()) 1 else -1
        lines[i] = lines[i].substringBeforeLast(' ') + " " + (n + sign * nudge)
    }
    return lines.joinToString("\n")
}

// A child whose samples all clamp to one value (all black, say) is dead: draw seeds until eight live.
val children =
    generateSequence(1) { it + 1 }
        .map { seed -> mutate(parent, Random(seed)) }
        .filter { tree -> jxlArt(tree).let { it.max() - it.min() > 0.05f } }
        .take(8)
        .toList()
showImgGrid(
    *children.mapIndexed { i, tree -> "child ${i + 1}" to jxlArt(tree) }.toTypedArray(),
    columns = 4,
    cellSide = 220,
)
children.forEachIndexed { i, tree -> println("child ${i + 1}: " + tree.lines().drop(3).joinToString(" ")) }
