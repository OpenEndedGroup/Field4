package afield.media.capture

import afield.data.table.div
import afield.data.table.get
import afield.data.table.minus
import afield.data.table.plus
import afield.data.table.rem
import afield.data.table.times
import afield.document.graph.box
import afield.runtime.execution.plus
import afield.runtime.lifecycle.plus
import afield.runtime.lifecycle.rem

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class NativeCaptureTargetTest {
    private fun node(vararg windows: String, parents: List<String> = emptyList()) =
        NativeCaptureBox(parents, windows.toList())

    @Test
    fun resolvesTargetRatherThanLastWindowInDocument() {
        val boxes = linkedMapOf("a" to node("window-a"), "b" to node("window-b"))
        assertEquals("window-a", resolveNativeCaptureTarget(boxes, "a"))
        assertEquals("window-b", resolveNativeCaptureTarget(boxes, "b"))
    }

    @Test
    fun identicalBoxIdsInSeparateDocumentsResolveSeparately() {
        val a = mapOf("renderer" to node("a-window"))
        val b = mapOf("renderer" to node("b-window"))
        assertEquals("a-window", resolveNativeCaptureTarget(a, "renderer"))
        assertEquals("b-window", resolveNativeCaptureTarget(b, "renderer"))
    }

    @Test
    fun nearestParentWinsAndCyclesTerminate() {
        val boxes = mapOf(
            "child" to node(parents = listOf("near")),
            "near" to node("near-window", parents = listOf("far", "child")),
            "far" to node("far-window")
        )
        assertEquals("near-window", resolveNativeCaptureTarget(boxes, "child"))
        assertFailsWith<IllegalStateException> {
            resolveNativeCaptureTarget(mapOf("a" to node(parents = listOf("b")),
                "b" to node(parents = listOf("a"))), "a")
        }
    }

    @Test
    fun unknownUidCannotFallBackToAnExistingWindow() {
        val error = assertFailsWith<NativeCaptureTargetException> {
            resolveNativeCaptureTarget(mapOf("local" to node("window")), "foreign")
        }
        assertTrue(error.message!!.contains("No box 'foreign' in this document"))
    }

    @Test
    fun untargetedCaptureRequiresOneDistinctWindow() {
        assertEquals("shared", resolveNativeCaptureTarget(mapOf(
            "a" to node("shared", "shared"), "b" to node("shared")), null))
        assertFailsWith<NativeCaptureTargetException> {
            resolveNativeCaptureTarget(mapOf("a" to node("a"), "b" to node("b")), null)
        }
        assertFailsWith<IllegalStateException> { resolveNativeCaptureTarget(emptyMap<String, NativeCaptureBox<String>>(), null) }
    }

    @Test
    fun ambiguousParentsFailRatherThanChoosingTraversalOrder() {
        assertFailsWith<NativeCaptureTargetException> {
            resolveNativeCaptureTarget(mapOf(
                "child" to node(parents = listOf("a", "b")),
                "a" to node("window-a"), "b" to node("window-b")
            ), "child")
        }
    }

    @Test
    fun aMissFromABoxThatOnlyFindsTheWindowByNameSaysWhichBoxHoldsIt() {
        // psw_five: the wall window lives on `window`; `psw-five-wall` reaches it with root.named(...),
        // so it is neither the holder nor its child, and --uid psw-five-wall found nothing.
        val boxes = mapOf(
            "psw-five-wall" to NativeCaptureBox(emptyList(), emptyList<String>(), "PSW Five wall"),
            "d69d" to NativeCaptureBox(emptyList(), listOf("PSW Five · wall"), "window"),
        )
        val error = assertFailsWith<IllegalStateException> { resolveNativeCaptureTarget(boxes, "psw-five-wall") }
        assertTrue(error.message!!.contains("window [d69d]: \"PSW Five · wall\""), error.message)
        assertTrue(error.message!!.contains("--window"), error.message)
    }

    @Test
    fun aWindowCanBeNamedByPartOfItsTitle() {
        val boxes = mapOf(
            "window" to NativeCaptureBox(emptyList(), listOf("PSW Five · wall", "PSW Five · wall")),
            "debug" to NativeCaptureBox(emptyList(), listOf("Debug")),
        )
        assertEquals("PSW Five · wall", resolveNativeCaptureByTitle(boxes, "five · WALL") { it })
        val none = assertFailsWith<NativeCaptureTargetException> { resolveNativeCaptureByTitle(boxes, "left eye") { it } }
        assertTrue(none.message!!.contains("\"Debug\""), "a miss lists the open windows: ${none.message}")
        assertFailsWith<IllegalArgumentException> { resolveNativeCaptureByTitle(boxes, "") { it } }
    }
}
