package afield.ai.retrieval

import kotlin.test.Test
import kotlin.test.assertEquals

class SemanticRetrievalRankingTest {
    @Test
    fun givesAnExactDeclarationPriorityOverRelatedResults() {
        val hits = listOf(
            hit("guide", path = "guide.md", symbol = "CanvasCamera"),
            hit("helper", path = "Camera.kt", symbol = "CameraHelper", scale = "declaration"),
            hit("declaration", path = "Canvas.kt", symbol = "afield.CanvasCamera", scale = "declaration"),
        )

        assertEquals(listOf("declaration", "guide"), select(hits, "CanvasCamera", 2))
        assertEquals(listOf("declaration"), select(hits, "`afield.CanvasCamera`", 1))
        assertEquals(listOf("guide"), select(hits, "CanvasCamera setup", 1))
        assertEquals(listOf("guide"), select(hits, "canvasCamera", 1))
    }

    @Test
    fun givesDistinctPagesRoomAndKeepsSiblingsForBackfill() {
        val hits = listOf(
            hit("first", path = "guide.md", symbol = "Guide › Feedback", kind = "docs-section"),
            hit("continuation", path = "guide.md", symbol = "Guide › Feedback", kind = "docs-section"),
            hit("otherSection", path = "guide.md", symbol = "Guide › Setup", kind = "docs-section"),
            hit("thirdSection", path = "guide.md", symbol = "Guide › Troubleshooting", kind = "docs-section"),
            hit("otherGuide", path = "examples.md", symbol = "Examples › Feedback", kind = "docs-section"),
        )

        assertEquals(listOf("first", "otherSection", "otherGuide"), select(hits, "previous frame feedback", 3))
        assertEquals(
            listOf("first", "otherSection", "otherGuide", "continuation", "thirdSection"),
            select(hits, "previous frame feedback", 5),
        )
    }

    @Test
    fun treatsFilesAndBoxesAsSourcesAndKeepsVectorOnlyEvidence() {
        val hits = listOf(
            hit("boxCode", path = "project/a_code_.kt", document = "project", box = "a"),
            hit("boxVertex", path = "project/a_vertex_.glsl", document = "project", box = "a"),
            hit("boxFragment", path = "project/a_fragment_.glsl", document = "project", box = "a"),
            hit("firstDecl", path = "Source.kt", scale = "declaration"),
            hit("secondDecl", path = "Source.kt", scale = "declaration"),
            hit("thirdDecl", path = "Source.kt", scale = "declaration"),
            hit("vectorOnly", path = "project/b_code_.kt", document = "project", box = "b").copy(vectorRank = 2),
        )

        assertEquals(
            listOf("boxCode", "boxVertex", "firstDecl", "secondDecl", "vectorOnly"),
            select(hits, "where did I draw this", 5),
        )
    }

    private fun select(hits: List<SemanticRetrievalHit>, query: String, limit: Int): List<String> =
        SemanticRetrievalService.selectHits(hits, query, limit).map { it.id }

    private fun hit(
        id: String,
        path: String,
        symbol: String = id,
        scale: String = "container",
        kind: String = "file",
        document: String = "",
        box: String = "",
    ): SemanticRetrievalHit = SemanticRetrievalHit(
        id = id,
        scale = scale,
        corpus = when {
            document.isNotEmpty() -> "workspace"
            path.endsWith(".md") -> "documentation"
            else -> "field-internals"
        },
        kind = kind,
        symbol = symbol,
        title = id,
        path = path,
        line = 1,
        documentName = document,
        boxId = box,
        score = 1.0,
    )
}
