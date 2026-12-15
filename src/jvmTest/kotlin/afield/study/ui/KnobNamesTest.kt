package afield.study.ui

import afield.data.collections.get
import afield.data.collections.invoke
import afield.data.collections.s
import afield.data.collections.times
import afield.document.graph.minusAssign
import afield.document.graph.plusAssign
import afield.document.properties.compareTo
import afield.graphics.render.rangeTo
import afield.math.autodiff.compareTo
import afield.math.autodiff.div
import afield.math.autodiff.minus
import afield.math.autodiff.plus
import afield.math.autodiff.times
import afield.math.linalg.invoke
import afield.math.linalg.remAssign
import afield.math.linalg.set
import afield.math.linalg.times
import afield.math.linalg.x
import afield.math.units.div
import afield.math.units.minus
import afield.math.units.plus
import afield.math.units.times
import afield.media.image.open

import afield.document.graph.Box
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The names a study card's sliders are shown by ([KnobNames]): kept by the program's shape, read from a
 * model's reply, stored beside the study — and never asked for here, where no box is in a document.
 */
class KnobNamesTest {
    private val folders = mutableListOf<File>()

    @AfterTest
    fun removeFolders() = folders.forEach { it.deleteRecursively() }

    private val knobs = listOf(StudyKnob(0, 1, "5", "multiplies"), StudyKnob(1, 1, "0.2", "adds"))

    @Test
    fun turningANumberKeepsTheShapeButRewritingALineDoesNot() {
        val shape = KnobNames.shape("StackSL", "uv 5 * 0.2 +\n", knobs)
        assertEquals(shape, KnobNames.shape("StackSL", "uv 7.5 * -0.25 +\n", knobs), "the names outlive a kept number")
        assertNotEquals(shape, KnobNames.shape("StackSL", "uv 5 * 0.2 - \n", knobs))
        assertNotEquals(shape, KnobNames.shape("RectSL", "uv 5 * 0.2 +\n", knobs))
        assertEquals(KnobNames.shape("StackSL", "fbm3 x2\n", emptyList()), KnobNames.shape("StackSL", "fbm3 x2\n", emptyList()),
            "digits inside a word are the word, not a number")
        assertNotEquals(KnobNames.shape("StackSL", "fbm3\n", emptyList()), KnobNames.shape("StackSL", "fbm4\n", emptyList()))
    }

    @Test
    fun aReplyIsReadForTheKnobsAskedAbout() {
        val reply = "Here you are:\n```json\n{\"0\": \"wave count\", \"k1\": \"drift speed.\", \"7\": \"not asked\", \"x\": \"junk\"}\n```"
        assertEquals(mapOf(0 to "wave count", 1 to "drift speed"), KnobNames.parse(reply, setOf(0, 1)))
        assertEquals(emptyMap(), KnobNames.parse("no json here", setOf(0)))
    }

    @Test
    fun thePromptCarriesTheProgramAndWhatReadsEachNumber() {
        val prompt = KnobNames.prompt("StackSL", "StackSL is a stack language.", "# waves\nuv 5 * 0.2 +\n", knobs)
        assertTrue("   2  uv 5 * 0.2 +" in prompt, prompt)
        assertTrue("k0 · line 1 · 5 · multiplies" in prompt && "k1 · line 1 · 0.2 · adds" in prompt, prompt)
        assertTrue("Return only JSON" in prompt)
    }

    @Test
    fun storedNamesAreShownAndNothingIsAskedForABoxInNoDocument() {
        val directory = Files.createTempDirectory("knob-names").toFile().also { folders += it }
        val source = "uv 5 * 0.2 +\n"
        assertNull(KnobNames.names("StackSL", "", source, knobs, directory, ask = false) {}, "nothing stored, nothing asked")
        val key = KnobNames.shape("StackSL", source, knobs)
        File(directory, "knob-names.json").writeText("""{"$key": {"model": "test", "names": {"0": "wave count", "1": "drift"}}}""")
        assertEquals(mapOf(0 to "wave count", 1 to "drift"), KnobNames.names("StackSL", "", "uv 9 * 0.1 +\n", knobs, directory, ask = false) {})
        assertFalse(KnobNames.shouldAsk(Box("knob-names-test")), "a box in no open document never asks")
    }

    // psw_five, 2026-12-15: an agent harness had touched the document, so it stayed agent-managed and
    // no slider was ever named, though a person had it open all day. Who is looking decides now.
    @Test
    fun aPersonLookingGetsNamesEvenOnADocumentAnAgentTouched() {
        assertTrue(KnobNames.shouldAsk(agentManaged = false, watchedByPerson = true, flag = null))
        assertTrue(KnobNames.shouldAsk(agentManaged = true, watchedByPerson = true, flag = null), "a person is looking")
        assertFalse(KnobNames.shouldAsk(agentManaged = true, watchedByPerson = false, flag = null), "agent-only and headless runs never ask")
        assertTrue(KnobNames.shouldAsk(agentManaged = true, watchedByPerson = false, flag = "1"), "unless forced on")
    }
}
