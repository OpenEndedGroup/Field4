package afield.ai.conversation

import kotlin.test.Test
import kotlin.test.assertEquals

/** Emphasis in [aiChatMarkdownHtml] may contain code, math, links and other emphasis, and never starts inside them. */
class AiChatMarkdownNestingTest {

    private fun check(source: String, expected: String) =
        assertEquals("<div class=\"ai-chat-markdown\"><p>$expected</p></div>", aiChatMarkdownHtml(source), source)

    private fun math(tex: String) = "<span class=\"ai-math\" data-tex=\"$tex\">\$$tex\$</span>"
    private fun link(label: String) = "<a href=\"https://a.b/c\" target=\"_blank\" rel=\"noopener noreferrer\">$label</a>"

    @Test
    fun `bold and italic may contain code`() {
        check("**Lower `trigger` slowly** now", "<strong>Lower <code>trigger</code> slowly</strong> now")
        check("**Raise `trigger`** now", "<strong>Raise <code>trigger</code></strong> now")
        check("**`a`** and *`b`* and ***`c` d***", "<strong><code>a</code></strong> and <em><code>b</code></em> and <strong><em><code>c</code> d</em></strong>")
        check("**`sin(r * 3.6)` and `x ** 2`** end", "<strong><code>sin(r * 3.6)</code> and <code>x ** 2</code></strong> end")
    }

    @Test
    fun `bold may contain math and links`() {
        check("**set \$a*b\$**\$y\$", "<strong>set ${math("a*b")}</strong>${math("y")}")
        check("**see [the `x` page](https://a.b/c)**", "<strong>see ${link("the <code>x</code> page")}</strong>")
        check("[**a** b](https://a.b/c)\$y\$", link("<strong>a</strong> b") + math("y"))
    }

    @Test
    fun `bold may contain italic and italic may contain bold`() {
        check("**a *b* c** d", "<strong>a <em>b</em> c</strong> d")
        check("**a *b***", "<strong>a <em>b</em></strong>")
        check("*a **b** c*", "<em>a <strong>b</strong> c</em>")
        check("*x **a *b* c** y", "*x <strong>a <em>b</em> c</strong> y")
    }

    @Test
    fun `unpaired markers and multiplication stay literal`() {
        check("**open `a` only", "**open <code>a</code> only")
        check("a*`b` + `c`*d", "a*<code>b</code> + <code>c</code>*d")
        check("2 * `x` * 3 and ****", "2 * <code>x</code> * 3 and ****")
    }
}
