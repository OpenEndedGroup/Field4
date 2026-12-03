package afield.ai.retrieval

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.apache.lucene.analysis.standard.StandardAnalyzer
import org.apache.lucene.index.IndexWriter
import org.apache.lucene.index.IndexWriterConfig
import org.apache.lucene.store.FSDirectory

/**
 * A rebuild keeps the index documents of unchanged capsules and embeds only the rest. On 2026-12-03
 * two changed documents re-embedded all 171,121 capsules, on five cores, for hours.
 */
class SemanticIncrementalRebuildTest {
    private val unchanged = SemanticCapsule(
        id = "kotlin:afield/A.kt:foo", scale = "symbol", corpus = "kotlin", kind = "function", symbol = "foo",
        title = "foo", path = "afield/A.kt", line = 12, endLine = 20, signature = "fun foo(): Int",
        documentation = "Answers.", source = "fun foo(): Int = 42"
    )
    private val legacy = SemanticCapsule(
        id = "docs:page.md#intro", scale = "section", corpus = "docs", kind = "section", symbol = "intro",
        title = "Intro", path = "page.md", line = 1, documentation = "An introduction.", source = "x".repeat(40_000)
    )

    @Test
    fun anIndexDocumentIsRecognisedByItsHashOrForAnOlderIndexByItsStoredFields() {
        val path = Files.createTempDirectory("semantic-incremental")
        FSDirectory.open(path).use { directory ->
            IndexWriter(directory, IndexWriterConfig(StandardAnalyzer())).use { writer ->
                with(SemanticRetrievalService) {
                    writer.addDocument(unchanged.toLuceneDocument(null, null))
                    // An index built before documents carried a content hash.
                    writer.addDocument(legacy.toLuceneDocument(null, null).also { it.removeField("contentHash") })
                }
                writer.commit()
            }
        }
        val keys = SemanticRetrievalService.existingCapsuleKeys(path)

        assertEquals(unchanged.contentHash(), keys[unchanged.id])
        assertEquals("stored:" + legacy.storedKey(), keys[legacy.id])
        assertNotEquals(unchanged.copy(source = "fun foo(): Int = 43").contentHash(), keys[unchanged.id])
        assertNotEquals("stored:" + legacy.copy(documentation = "Changed.").storedKey(), keys[legacy.id])
    }

    @Test
    fun aMissingIndexHasNoKeysSoEveryCapsuleIsEmbedded() {
        assertEquals(emptyMap(), SemanticRetrievalService.existingCapsuleKeys(Files.createTempDirectory("semantic-empty")))
    }

    @Test
    fun anEmbeddingThreadRunsAtBackgroundPriorityWhereTheKernelOffersIt() {
        var lowered = false
        val thread = Thread { lowered = BackgroundPriority.lowerCurrentThread() }
        thread.start()
        thread.join()
        val os = System.getProperty("os.name").lowercase()
        if (os.contains("mac") || os.contains("linux")) assertTrue(lowered, "setpriority did not lower the thread on $os")
        assertEquals(2, semanticEmbedThreadsSetting())
    }
}
