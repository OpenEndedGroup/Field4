package afield.animation.keyframes

import afield.math.linalg.Vector4f
import afield.runtime.lifecycle.Runloop
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class KeyframeAnimationTest {
    private fun tick() = Runloop.runLoop.main.frame()

    @Test fun snapshotsLiveValuesAndStepsTextOnlyAtTheEnd() {
        val scope = KeyframeScope()
        val live = Vector4f(1f, 2f, 3f, 4f)
        val goal = Vector4f(1f, 2f, 3f, 8f)
        val text = mutableListOf("before")
        scope.target("foo", { live }, { live.set(it as Vector4f) })
        scope.stringTarget("label", { text.last() }, { text.add(it) })
        scope.floatTarget("same", { 1f }, { error("unchanged lane written") })
        scope.floatTarget("other", { error("unrelated lane read") }, {})
        val look = scope.Key("foo" to Vector4f())
        assertSame(look, look.updateAndAnimateTo(4) {
            this["foo"] = goal
            this["label"] = "after"
            this["same"] = 1f
        })
        goal.w = 100f
        assertEquals(4f, live.w)
        for (expected in 5..8) {
            tick()
            assertEquals(expected.toFloat(), live.w)
            assertEquals(if (expected == 8) 2 else 1, text.size)
        }
        assertEquals("after", text.last())
    }

    @Test fun freshKeyRedirectsOnlyOverlappingLanesAndImmediateRecallWins() {
        val scope = KeyframeScope()
        var x = 0f
        var y = 0f
        scope.floatTarget("x", { x }, { x = it })
        scope.floatTarget("y", { y }, { y = it })
        scope.Key().updateAndAnimateTo(4) { this["x"] = 8f; this["y"] = 4f }
        tick()
        assertEquals(2f, x)
        scope.Key().updateAndAnimateTo(2) { this["x"] = -2f }
        tick()
        assertEquals(0f, x)
        assertEquals(2f, y)
        scope.Key().updateAndApply { this["x"] = 12f }
        tick()
        tick()
        assertEquals(12f, x)
        assertEquals(4f, y)
        scope.Key().updateAndAnimateTo(0) { this["x"] = 3f }
        assertEquals(3f, x)
        assertFailsWith<IllegalArgumentException> { scope.Key().updateAndAnimateTo(-1) {} }
    }
}
