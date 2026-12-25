package afield.ai.tools

import afield.ai.agent.BoxCodeIdiomNotes
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** [BoxStyle]: the root page, topics by id and by checker rule, and agreement with `tools/box_style.py`. */
class BoxStyleTest {
    private val pages = Files.createTempDirectory("box-style-").toFile().apply {
        deleteOnExit()
        resolve("index.md").writeText("---\nchecks: [root-rule]\n---\n# Root\n- One. [one-topic]\n")
        resolve("one-topic.md").writeText("---\nid: one-topic\nchecks: [a-rule, b-rule]\nsee: []\n---\n# One\n\n[docs](../../../public/docs/x.md#y)\n")
        resolve("two-topic.md").writeText("---\nid: two-topic\nchecks: []\n---\n# Two\n")
    }

    @Test fun noTopicsIsTheRootPage() {
        assertEquals("# Root\n- One. [one-topic]", BoxStyle.read(emptyList(), pages).text)
    }

    @Test fun topicsComeOnceEachInTheOrderAskedByIdOrRule() {
        val read = BoxStyle.read(listOf("two-topic", "[one-topic]", "b-rule"), pages)
        assertTrue(read.success, read.message)
        assertEquals("# Two\n\n# One\n\n[docs](public/docs/x.md#y)", read.text)
        assertEquals("# Root\n- One. [one-topic]", BoxStyle.read(listOf("root-rule"), pages).text)
    }

    @Test fun anUnknownTopicListsTheTopics() {
        val read = BoxStyle.read(listOf("one-topic", "nope"), pages)
        assertFalse(read.success)
        assertEquals("No box style topic 'nope'. Topics: one-topic, two-topic.", read.message)
    }

    @Test fun theToolIsOfferedAndReadsTheCheckoutsPages() {
        val tools = ToolRegistry().also(::registerBuiltInAgentTools)
        val read = tools.executeByName(ToolExecutionContext(), "BoxStyleRequest", """{"topics":["redundant-renderer"]}""") as BoxStyleResult
        assertTrue(read.success && read.text.startsWith("# `renderer` is already in scope"), read.toString())
    }

    /** The shell and MCP read the pages in Python: every page must come out the same from both. */
    @Test fun pythonServesTheSameText() {
        val dir = assertNotNull(BoxStyle.directory())
        val ids = dir.listFiles { f -> f.extension == "md" }!!.map { it.nameWithoutExtension }.sorted()
        val process = ProcessBuilder(listOf("python3", "tools/box_style.py") + ids)
            .directory(dir.parentFile.parentFile.parentFile).redirectErrorStream(true).start()
        val printed = process.inputStream.bufferedReader().readText()
        assertTrue(process.waitFor(30, TimeUnit.SECONDS) && process.exitValue() == 0, printed)
        assertEquals(BoxStyle.read(ids).text, printed.trimEnd())
    }

    @Test fun everyTopicAnIdiomNoteNamesExists() {
        val flines = sequenceOf("lines(fline { moveTo(0, 0) })")
        val notes = BoxCodeIdiomNotes.notes("data class P(val x: Double, val y: Double) { operator fun plus(p: P) = p }\nval s = \"<svg></svg>\"", flines)
        assertEquals(2, notes.size, notes.toString())
        notes.forEach { note ->
            val topic = assertNotNull(Regex("BoxStyleRequest topic `([\\w-]+)`").find(note), note).groupValues[1]
            assertTrue(BoxStyle.read(listOf(topic)).success, topic)
        }
    }
}
