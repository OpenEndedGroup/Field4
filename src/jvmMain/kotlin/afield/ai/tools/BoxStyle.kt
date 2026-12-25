package afield.ai.tools

import com.fasterxml.jackson.annotation.JsonClassDescription
import com.fasterxml.jackson.annotation.JsonPropertyDescription
import java.io.File

/**
 * How box code is written in Field, read one topic at a time: a root page of one-line rules, and a short
 * page per rule with the reason, an example and the exceptions.
 *
 * The pages are `dev_docs/agents/box_style` in the checkout Field runs from, read on every call so an edit
 * is live at once. `tools/box_style.py` and the MCP tool `field_box_style` serve the same pages by the same
 * rules; `tools/test_box_style.py` and `BoxStyleTest` hold the two together.
 */

@JsonClassDescription("Read how box code is written in Field. Call it with no topics before writing or reviewing box code: you get about 550 tokens, " +
    "one line per rule, each naming a topic. Pass topics to get the reason, an example, the exceptions and docs links; ask for several at once. " +
    "A note on code you wrote names its topic too. Returns the pages as Markdown. An unknown topic fails with success=false and lists the topics. " +
    "e.g. topics = [`plain-vars`, `share-a-value`].")
@AgentToolMeta("style", effects = [ToolEffect.FILESYSTEM_READ])
data class BoxStyleRequest(
    /** Topic ids, or `checkBoxIdioms` rule names; empty for the root page. */
    @JsonPropertyDescription("Topic ids from the root page, or checkBoxIdioms rule names; empty for the root page.")
    val topics: List<String> = emptyList(),
)

/** The pages asked for, as Markdown in [text], or why there are none in [message]. */
data class BoxStyleResult(val success: Boolean, val message: String, val text: String = "")

/** The box style pages: [read] is the tool, [topicForRule] is how a `checkBoxIdioms` rule finds its reason. */
internal object BoxStyle {
    const val ROOT_PAGE = "index"
    private const val PATH = "dev_docs/agents/box_style"
    private val FRONT_MATTER = Regex("""\A---\n(.*?)\n---\n+""", RegexOption.DOT_MATCHES_ALL)
    private val CHECKS = Regex("""(?m)^checks:\s*\[(.*)]\s*$""")

    /** Links are written relative to the page; the reader opens them from the top of the repository. */
    private val DOC_LINK = Regex("""]\((?:\.\./)+(?=public/)""")

    private data class Topic(val body: String, val checks: List<String>)

    /** The pages' folder in the checkout Field runs from, or null when there is no checkout above it. */
    fun directory(): File? = generateSequence(File(System.getProperty("user.dir")).absoluteFile) { it.parentFile }
        .map { File(it, PATH) }.firstOrNull { it.isDirectory }

    private fun load(dir: File): Map<String, Topic> = dir.listFiles { f -> f.extension == "md" }.orEmpty().sortedBy { it.name }
        .associate { page ->
            val text = page.readText()
            val front = FRONT_MATTER.find(text)
            val checks = front?.let { CHECKS.find(it.groupValues[1]) }?.groupValues?.get(1).orEmpty()
            page.nameWithoutExtension to Topic(
                text.substring(front?.range?.let { it.last + 1 } ?: 0).replace(DOC_LINK, "](").trim(),
                checks.split(",").map(String::trim).filter(String::isNotEmpty),
            )
        }

    /** The topic whose page explains the `checkBoxIdioms` rule [rule], or null. */
    fun topicForRule(rule: String, dir: File? = directory()): String? = dir?.let { topicForRule(rule, load(it)) }

    private fun topicForRule(rule: String, topics: Map<String, Topic>): String? =
        topics.entries.firstOrNull { rule in it.value.checks }?.key

    /** The pages of [names], each once and in the order asked; the root page when none are named. */
    fun read(names: List<String>, dir: File? = directory()): BoxStyleResult {
        val topics = dir?.let(::load) ?: return BoxStyleResult(false, "The box style pages are not in this checkout.")
        val found = names.ifEmpty { listOf(ROOT_PAGE) }.map { name ->
            val key = name.trim().trim('[', ']', '`').lowercase()
            key.takeIf { it in topics } ?: topicForRule(key, topics) ?: return BoxStyleResult(false,
                "No box style topic '$name'. Topics: ${topics.keys.filter { it != ROOT_PAGE }.joinToString()}.")
        }.distinct()
        return BoxStyleResult(true, "Read ${found.joinToString()}.", found.joinToString("\n\n") { topics.getValue(it).body })
    }
}

internal fun registerBoxStyleTools(tools: ToolRegistry) {
    tools.register(BoxStyleRequest::class.java, { BoxStyle.directory() != null }) { _, req -> BoxStyle.read(req.topics) }
}
