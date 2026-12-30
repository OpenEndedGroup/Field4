package afield.lang.logo

import afield.document.graph.Box
import afield.math.linalg.vec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** What a Logo box and the boxes around it share: its drawing, its variables, and properties lent both ways. */
class LogoBoxTest {

    private fun logoBox(id: String) = Box(id).also {
        it.name = id
        it.ke = LogoExecution(it)
    }

    private fun link(parent: Box, child: Box) {
        parent.children.add(child)
        child.parents.add(parent)
    }

    @Test
    fun `Kotlin takes a drawing as FLines, and they are copies`() {
        val box = logoBox("logo-lines")
        box.logo.run("repeat 4 [fd 100 rt 90] setpc \"red fd 50")
        val lines = box.logoLines
        assertEquals(listOf(5, 2), lines.map { it.nodes.size }, "one line for each color")
        assertEquals(-100.0, lines[0].nodes[1].to.y.toDouble(), 1e-6, "y goes down in an FLine")
        lines[0].moveTo(0.0, 0.0)
        assertEquals(5, box.logoLines[0].nodes.size)
    }

    @Test
    fun `Kotlin reads and sets a variable`() {
        val box = logoBox("logo-variables")
        box.logo["angle"] = 40
        assertEquals(41.0, box.logo.run("make \"angle :angle + 1 :angle"))
        assertEquals(41.0, box.logo["angle"])
    }

    @Test
    fun `a Logo box borrows a color and a number from its parent`() {
        val box = logoBox("logo-borrows")
        val lender = Box("logo-lender")
        link(lender, box)
        lender.setPropertyRaw("ink", vec(1.0, 0.5, 0.0, 1.0), false)
        lender.setPropertyRaw("pace", 200.0, false)
        assertEquals("[100 50 0]", logoShow(box.logo.run("boxprop \"ink")!!))
        assertEquals(240.0, box.logo.run("40 + boxprop \"pace"))
        box.logo.run("setboxprop \"steps 7")
        assertEquals(7.0, box.getPropertyRaw("steps"))
        assertTrue("nothing" in assertFailsWith<LogoError> { box.logo.run("boxprop \"nothing") }.full)
    }

    @Test
    fun `a box that isn't Logo says so`() {
        val plain = Box("plain").also { it.name = "plain" }
        val said = assertFailsWith<IllegalStateException> { plain.logoLines }.message!!
        assertTrue("'plain' is not a Logo box" in said)
        assertTrue("Set Main Language: Logo" in said && "named(" in said)
    }
}
