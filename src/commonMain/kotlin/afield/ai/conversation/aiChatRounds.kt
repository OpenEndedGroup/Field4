package afield.ai.conversation

/**
 * # Rounds: a run of tool activity between two pieces of text
 *
 * The chat panel folds each round to one line ("1 program · 4 tool calls · 22 s · 1 failed · 1 edit · 3 build
 * steps"); the chat archive gives agents the same line when they read a chat. Both describe a round with
 * [AiChatRound], so what a reader sees and what a lens-writing agent reads agree.
 */
class AiChatRound(val blocks: List<AiChatBlock>, families: AiChatToolFamilies?) {
    /** Every tool call, those a tool program made included. The program itself is one of [programs], not a call. */
    val calls: List<AiChatToolCall> = blocks.flatMap { b -> if (b.isProgram) b.programCalls() else listOfNotNull(b.toolCall()) }

    /** Tool programs: each is one block in the open round, however many of [calls] it made (none, if it only computed). */
    val programs: Int = blocks.count { it.isProgram }

    /** Time in top-level calls; a program's own time already covers the calls inside it. */
    val ms: Long = blocks.sumOf { it.toolCall()?.ms ?: 0L }

    /** Each top-level call's time, in order: what the panel's sparkline draws. Not in [line], which agents read. */
    val callMs: List<Long> = blocks.mapNotNull { it.toolCall()?.ms }

    /** Failed calls, and programs that failed with no failed call to show for it. */
    val failed: Int = calls.count { !it.ok } +
        blocks.count { b -> b.isProgram && b.toolCall()?.ok == false && b.programCalls().all { it.ok } } + blocks.count { it.title.startsWith("Failed") || it.title.startsWith("Error") }

    private val failedEdits = calls.filter { !it.ok && (families?.familyOf(it.name) == "design" || it.name == "PatchBoxText") }

    /** Families that have a `count` noun, in catalog order, with how many calls fell in each. */
    val families: List<Pair<AiChatToolFamilies.Family, Int>> = families?.let { f ->
        val counts = calls.filterNot { it in failedEdits }.groupingBy { f.familyOf(it.name) }.eachCount()
        f.families.filter { it.count.size >= 2 }.mapNotNull { fam -> counts[fam.name]?.let { fam to it } }
    } ?: emptyList()

    /** The live item of a running turn, if this round holds it. */
    val live: AiChatBlock? = blocks.lastOrNull { it.role == "progress-open" }

    /** "2 programs · 6 tool calls"; whichever there are none of is left out. */
    fun callsText(): String = listOfNotNull(
        if (programs == 0) null else if (programs == 1) "1 program" else "$programs programs",
        if (calls.isEmpty() && programs > 0) null else if (calls.size == 1) "1 tool call" else "${calls.size} tool calls",
    ).joinToString(" · ")

    fun failedText(): String {
        val compiles = calls.count { !it.ok && it.name == "CompileKotlin" }
        val rejected = failedEdits.count { it.message?.startsWith("No edits written") == true }
        val edits = failedEdits.size - rejected
        val other = failed - compiles - failedEdits.size
        return buildList {
            if (compiles > 0) add(if (compiles == 1) "1 compile failed" else "$compiles compiles failed")
            if (rejected > 0) add(if (rejected == 1) "1 edit rejected" else "$rejected edits rejected")
            if (edits > 0) add(if (edits == 1) "1 edit failed" else "$edits edits failed")
            if (other > 0) add("$other failed")
        }.joinToString(" · ")
    }
    fun familyText(family: AiChatToolFamilies.Family, n: Int): String = "$n ${if (n == 1) family.count[0] else family.count[1]}"

    /** The summary line as plain text. */
    fun line(): String = buildList {
        add(callsText())
        if (ms > 0) add(formatAiChatDuration(ms))
        if (failed > 0) add(failedText())
        families.forEach { (f, n) -> add(familyText(f, n)) }
    }.joinToString(" · ")

    companion object {

        /** A run of progress blocks folds into a round when it holds a tool call and something besides it. */
        fun folds(run: List<AiChatBlock>): Boolean = run.size >= 2 && run.any { it.toolCall() != null }
    }
}

fun formatAiChatDuration(ms: Long): String = when {
    ms < 1000 -> "<1 s"
    ms < 10_000 -> "${ms / 1000}.${(ms / 100) % 10} s"
    ms < 60_000 -> "${ms / 1000} s"
    ms < 3_600_000 -> "${ms / 60_000} min"
    else -> "${ms / 3_600_000} h ${(ms % 3_600_000) / 60_000} min"
}
