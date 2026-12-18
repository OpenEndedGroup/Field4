package afield.document.context

import afield.app.commands.Action
import afield.app.commands.actions
import afield.document.graph.Box
import afield.graphics.vulkan.Renderer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A child run beneath a stopped renderer box is told which box to launch, instead of only
 * `must pass in a value for context parameter …Renderer`.
 *
 * Stopping the renderer box (or the first half of a stop-and-relaunch) removes its `renderer`
 * property; the child finds the new one by itself once the renderer box runs again, so the message
 * is the whole fix for this case. See `dev_docs/renderer_teardown_order.md`.
 */
class MissingRendererMessageTest {
    private fun box(id: String, name: String) = Box(id).also { it.name = name }

    @Test
    fun `a stopped renderer box above the child is named, with its relaunch action`() {
        val rend = box("rend-1", "renderer")
        rend.setPropertyRaw("code", "prop<Renderer>(renderer)\nonce.renderer { Renderer(Window(\"Field\")) }", false)
        val child = box("child-1", "child")
        child.parents.add(rend)
        val plain = missingContextMessage(child, Renderer::class.java)
        assertTrue(plain.startsWith("must pass in a value for context parameter ${Renderer::class.java.name}"), plain)
        assertTrue("'renderer' above 'child' holds no renderer" in plain, plain)
        assertTrue("relaunch-stopped-dependents" !in plain, plain)

        rend.actions["relaunch-stopped-dependents"] = Action("Relaunch", "detail")
        val withAction = missingContextMessage(child, Renderer::class.java)
        assertTrue("run its 'relaunch-stopped-dependents' action" in withAction, withAction)
    }

    @Test
    fun `no renderer box above says connect, and other types keep the bare message`() {
        val other = box("other-1", "data")
        val child = box("child-2", "child")
        child.parents.add(other)
        assertTrue("connect it beneath a launched renderer box" in missingContextMessage(child, Renderer::class.java))
        assertEquals(
            "must pass in a value for context parameter java.lang.StringBuilder",
            missingContextMessage(child, StringBuilder::class.java),
        )
    }
}
