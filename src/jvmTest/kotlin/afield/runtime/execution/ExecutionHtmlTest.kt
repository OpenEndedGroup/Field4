package afield.runtime.execution

import kotlin.test.Test
import kotlin.test.assertEquals

class ExecutionHtmlTest {
    @Test
    fun errorTextPreservesLiteralEntitiesAndQuotes() {
        assertEquals("", escapeForHtml(null))
        assertEquals("&amp;lt; &amp; &lt;T&gt; 'x' \"y\"", escapeForHtml("&lt; & <T> 'x' \"y\""))
    }
}
