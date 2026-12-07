/* The checked-in corpus: tasks by kind and split, and the reasons boxes were not mined. */
val corpus = AgentEvalCorpus.load()
println("${corpus.tasks.size} tasks from ${corpus.transcripts} transcripts (${corpus.codeBoxes} code boxes)")
val rows =
    corpus.tasks
        .groupingBy { it.kind + " / " + it.split }
        .eachCount()
        .toSortedMap()
        .entries
        .joinToString("\n") { "| ${it.key} | ${it.value} |" }
val dropped = corpus.rejectionCounts().entries.take(12).joinToString("\n") { "| ${it.key} | ${it.value} |" }
markdown(
    "main",
    "| kind / split | tasks |\n|---|---|\n$rows\n\n| dropped because | boxes |\n|---|---|\n$dropped",
)
