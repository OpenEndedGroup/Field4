package afield.math.qe

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QETest {
    @Test
    fun provenance() {
        val trace = QE.compile("∃ x: x^2 = a ∧ x > 1")
        assertEquals(QEState.COMPLETE, trace.state, trace.error)
        assertEquals("(a >= 0 and a - 1 > 0)", trace.result)
        val delta = trace.steps.single { it.rule == "discriminant" }
        assertEquals(listOf("∃ x", "x^2 = a"), trace.origins(delta.id))
        assertTrue(delta in trace.affectedBy(trace.source.indexOf('a')))
        assertFalse(delta in trace.affectedBy(trace.source.indexOf('>')))
        assertTrue(trace.steps.last() in trace.downstream(delta.id))
        trace.edges.forEach { (a, b) ->
            assertTrue(a < b)
            assertTrue(trace[a] in trace.parents(b))
            assertTrue(trace[b] in trace.children(a))
        }
    }

    @Test
    fun independentJobs() {
        val a = QE.start("forall x: exists y: y>x")
        val b = QE.start("exists x: forall y: y>x")
        val prefix = a.stepsAfter(0)
        val t = a.await()
        assertEquals("true", t.result, t.error)
        assertEquals("false", b.await().result)
        assertEquals(t.steps, prefix + a.stepsAfter(prefix.size))
        a.close()
        assertEquals(QEState.COMPLETE, a.snapshot().state)
    }

    @Test
    fun keepsPartialWork() {
        val trace = QE.compile("exists x: x^3 = a")
        assertEquals(QEState.FAILED, trace.state)
        assertNull(trace.result)
        assertTrue(trace.steps.isNotEmpty())
        assertTrue(trace.error.orEmpty().contains("Degree 3"))
    }
}
