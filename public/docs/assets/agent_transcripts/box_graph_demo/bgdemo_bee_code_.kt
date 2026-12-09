// Bee handles nothing, so a message sent to Bee goes to the nearest box above it that
// handles that type: the Int to Comb, the String to Hive.
val number = 21
val question = "where is the honey?"

go {
    val doubled = sendAndAwait<Int, Int>(number).getOrNull()
    val answer = sendAndAwait<String, String>(question).getOrNull()
    markdown("Comb answered **$doubled**; ${answer ?: "nobody answered"}")
    check(doubled == number * 2) { "Comb should double $number, got $doubled" }
    check(answer == "Hive heard '$question' from Bee") { "Hive's answer was $answer" }
}
