package afield.ai.tools

import afield.ai.retrieval.SemanticRetrievalStatus
import kotlin.test.Test
import kotlin.test.assertEquals

class SemanticRetrievalScopeTest {
    @Test
    fun semanticSearchScopesAgentCallsAndHonorsExplicitTargets() {
        val tools = ToolRegistry().also(::registerBuiltInAgentTools)
        val requests = mutableListOf<SemanticRetrievalSearchRequest>()
        val context = ToolExecutionContext(semanticRetrievalSearch = { request ->
            requests += request
            SemanticRetrievalToolResult(true, "", SemanticRetrievalStatus(true, "", true))
        })

        tools.executeByName(context, "SemanticRetrievalSearchRequest", """{"query":"history"}""")
        tools.executeByName(context, "SemanticRetrievalSearchRequest", """{"query":"history","corpus":" ","corpora":[""]}""")
        tools.executeByName(context, "SemanticRetrievalSearchRequest", """{"query":"history","documentName":"demo","pathPrefix":"demo/"}""")
        tools.executeByName(context, "SemanticRetrievalSearchRequest", """{"query":"history","boxId":"box-1"}""")
        tools.executeByName(context, "SemanticRetrievalSearchRequest", """{"query":"history","corpus":"field-internals"}""")
        tools.executeByName(context, "SemanticRetrievalSearchRequest", """{"query":"history","corpus":"all"}""")
        tools.executeByName(context, "SemanticRetrievalSearchRequest", """{"query":"history","corpora":["documentation","tutorials"],"documentName":"demo"}""")
        tools.executeByName(context, "SemanticRetrievalSearchRequest", """{"query":"history","pathPrefix":"src/jvmMain/"}""")
        tools.executeByName(context, "TutorialCodeSearchRequest", """{"query":"history"}""")

        assertEquals(
            listOf("documentation", "documentation", "workspace", "workspace", "field-internals", "all", "", "", ""),
            requests.map { it.corpus },
        )
        assertEquals("demo", requests[2].documentName)
        assertEquals("box-1", requests[3].boxId)
        assertEquals(listOf("documentation", "tutorials"), requests[6].corpora)
        assertEquals("src/jvmMain/", requests[7].pathPrefix)
        assertEquals(listOf("tutorials"), requests[8].corpora)
    }
}
