// Answers Ints only. A String goes past it, up to Hive.
onMessage<Int> { reply(payload * 2) }
