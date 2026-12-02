// Answers any String sent to it, or to a box beneath it that does not answer Strings.
onMessage<String> { reply("Hive heard '$payload' from ${from?.name}") }
