// Bee handles nothing, so a message sent to Bee goes to the nearest box above it that
// handles that type: the Int to Comb, the String to Hive.
go {
    val doubled = thisBox.sendAndAwait<Int, Int>(21).getOrNull()
    val answer = thisBox.sendAndAwait<String, String>("where is the honey?").getOrNull()
    markdown("Comb answered **$doubled**; ${answer ?: "nobody answered"}")
    check(doubled == 42) { "Comb should double 21, got $doubled" }
    check(answer == "Hive heard 'where is the honey?' from Bee") { "Hive's answer was $answer" }
}
