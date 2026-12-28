package afield.ai.completion

import kotlin.test.Test
import kotlin.test.assertEquals

/** The reply format the Kotlin and shader autocompletes share. */
class Ai4CompletionReplyTest {
    @Test
    fun splitsCandidatesAndPairsTheirNotes() {
        val reply = "```\nfoo(<cursor>1)\n---\nbar()\n  .baz()\n<<<NOTES>>>\n1) first\n2. second\n   more\n```"
        assertEquals(
            listOf(CompletionCandidate("foo(1)", "first"), CompletionCandidate("bar()\n  .baz()", "second\nmore")),
            parseCompletionReply(reply, listOf("unused"))
        )
    }

    @Test
    fun commentaryStandsInForMissingNotes() {
        assertEquals(
            listOf(CompletionCandidate("a", "why"), CompletionCandidate("b", "why")),
            parseCompletionReply("a\n---\nb", listOf("why"))
        )
        assertEquals(emptyList(), parseCompletionReply("  ", emptyList()))
    }
}
