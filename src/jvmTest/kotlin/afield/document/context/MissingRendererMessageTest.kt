package afield.document.context

import afield.app.commands.Action
import afield.app.commands.actions
import afield.document.graph.Box
import afield.graphics.vulkan.Renderer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.Job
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

    @Test
    fun `a box whose Renderer word is only a helper, comment or string is not a renderer box`() {
        listOf(
            "val tracer = PathTracingRenderer(renderer, scene, env, 960, 540, camera).install()",
            "prop<StereoDiagramRenderer>(drawing) = StereoDiagramRenderer(renderer, stereo)",
            "val cuda = CudaVulkan.forRenderer(renderer)",
            "// the parent's Renderer(window) lives above\nprop<Renderer>(renderer)",
            "println(\"needs a Renderer(window) above\")",
            "/* Renderer( */ val r = fromContext<Renderer>()",
        ).forEach { assertFalse(codeConstructsRenderer(it), it) }
        listOf(
            "once.renderer {\n    window = Window(\"Field\")\n    Renderer(window)\n}",
            "val r = afield.graphics.vulkan.Renderer(window)",
            "renderer = Renderer (wall, gpu = gpu)",
            "once.renderer { makeMyRenderer() }",
        ).forEach { assertTrue(codeConstructsRenderer(it), it) }

        val tracerParent = box("tracer-1", "path tracer")
        tracerParent.setPropertyRaw("code", "val tracer = PathTracingRenderer(renderer, scene, env, 960, 540, camera)", false)
        val child = box("child-3", "child")
        child.parents.add(tracerParent)
        val message = missingContextMessage(child, Renderer::class.java)
        assertTrue("none of the boxes above 'child' ('path tracer') holds a Renderer" in message, message)
    }

    @Test
    fun `a helper-built renderer box is found from its teardown action, ahead of source matches`() {
        val sourceOnly = box("src-1", "looks like one")
        sourceOnly.setPropertyRaw("code", "val spare = Renderer(Window(\"spare\"))", false)
        val helperBuilt = box("helper-1", "helper renderer")
        helperBuilt.setPropertyRaw("code", "renderer = buildMyRenderer()", false)
        val child = box("child-4", "child")
        child.parents.add(sourceOnly)
        child.parents.add(helperBuilt)
        assertEquals(RendererOwnerEvidence.NONE, rendererOwnerEvidence(helperBuilt))
        helperBuilt.actions["relaunch-stopped-dependents"] = Action("Relaunch", "detail")
        assertEquals(RendererOwnerEvidence.TEARDOWN_ACTION, rendererOwnerEvidence(helperBuilt))
        val message = missingContextMessage(child, Renderer::class.java)
        assertTrue("the renderer box 'helper renderer' above 'child' holds no renderer" in message, message)
    }

    @Test
    fun `a running renderer box that has not set its renderer gets the async cause`() {
        val rend = box("rend-2", "renderer")
        rend.setPropertyRaw("code", "prop<Renderer>(renderer)\nstart { renderer = Renderer(Window(\"Field\")) }", false)
        val child = box("child-5", "child")
        child.parents.add(rend)
        val job = Job()
        try {
            rend.jobs.add(job)
            val message = missingContextMessage(child, Renderer::class.java)
            assertTrue("is running but has not set its renderer yet" in message, message)
            assertTrue("start { }" in message, message)
            assertTrue("was stopped" !in message, message)
        } finally {
            job.cancel()
        }
        assertTrue("was stopped, or has not been launched" in missingContextMessage(child, Renderer::class.java))
    }

    @Test
    fun `outside a running box the message names the async boundary`() {
        val error = runCatching { fromContext<Renderer>() }.exceptionOrNull()
        assertTrue(error is IllegalStateException, error.toString())
        assertTrue("start { }" in error.message!!, error.message)
        assertTrue("val r = fromContext<Renderer>()" in error.message!!, error.message)
    }

    @Test
    fun `the inherited renderer property message carries the same renderer-box cause`() {
        val rend = box("rend-3", "renderer")
        rend.setPropertyRaw("code", "prop<Renderer>(renderer)\nonce.renderer { Renderer(Window(\"Field\")) }", false)
        rend.actions["relaunch-stopped-dependents"] = Action("Relaunch", "detail")
        val child = box("child-6", "triangle")
        child.parents.add(rend)
        val message = afield.document.properties.missingInheritedPropertyMessage(child, "renderer", 1)
        assertTrue(message.startsWith("Can't find a value for inherited property 'renderer' in 'triangle' or the 1 box above it"), message)
        assertTrue("Here: the renderer box 'renderer' above 'triangle' holds no renderer right now" in message, message)
        assertTrue("'relaunch-stopped-dependents' action" in message, message)
        val window = afield.document.properties.missingInheritedPropertyMessage(child, "window", 1)
        assertTrue("Here:" !in window, window)
    }
}
