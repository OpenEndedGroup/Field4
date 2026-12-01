package afield.ai.tools

import afield.ai.agent.FieldGraphTools
import afield.ai.agent.InFieldAgentHarnessTest
import afield.app.server.SessionInformation
import afield.document.graph.Box
import java.nio.file.Files
import kotlin.test.*

/**
 * [DatalogSessionRequest] over several turns of one conversation: a relation asserted once and reused,
 * the document changing underneath it, a rule retracted mid-session, and a bad rule refused without
 * disturbing what was kept.
 */
class DatalogSessionToolsTest {

    private fun document(): SessionInformation {
        val dir = Files.createTempDirectory("ai4-datalog-").toFile().apply { deleteOnExit() }
        val root = Box("root").also { it.name = "root" }
        val info = SessionInformation(filename = dir.resolve("dl").absolutePath, documentName = "dl", root = root, ephemeral = true)
        root.inside = info
        return info
    }

    private fun SessionInformation.box(id: String, parent: Box?): Box {
        val b = Box(id).also { it.name = id }
        b.inside = this
        boxes[id] = b
        if (parent != null) { parent.children.add(b); b.parents.add(parent) }
        return b
    }

    private fun session(): Pair<SessionInformation, DatalogSession> {
        DatalogSessions.clear()
        val info = document()
        val ctx = ToolExecutionContext(fieldGraph = FieldGraphTools(info, InFieldAgentHarnessTest.FakeHost(emptyMap())))
        return info to DatalogSessions.of(ctx)!!
    }

    private fun DatalogSession.op(op: String, program: String = "") = run(DatalogSessionRequest(op, program))

    @Test
    fun keptRuleIsReusedFollowsTheDocumentAndRetractsMidSession() {
        val (info, s) = session()
        val loader = info.box("loader", null)
        val mesh = info.box("mesh", loader)
        info.box("shader", loader)
        info.box("draw", mesh)

        val kept = s.op("assert", "down(A, B) :- child(A, B). down(A, C) :- down(A, B), child(B, C).")
        assertTrue(kept.success, kept.message)
        assertEquals(listOf("down: 4 row(s)"), kept.relations)

        val first = s.op("query", "down(loader, X)")
        assertTrue(first.success, first.message)
        assertEquals(listOf("down"), first.usedKept)
        assertTrue("draw" in first.text && "shader" in first.text, first.text)

        // Turn two builds on turn one's relation rather than re-deriving it.
        assertTrue(s.op("assert", "leafBelow(A, X) :- down(A, X), !child(X, _).").success)
        val leaves = s.op("query", "leafBelow(loader, X)")
        assertEquals(listOf("leafBelow"), leaves.usedKept)
        assertTrue("draw" in leaves.text && "mesh" !in leaves.text, leaves.text)

        // The document changes between turns; the kept rules see it without being re-asserted.
        info.box("blur", info.boxes["draw"]!!)
        val after = s.op("query", "leafBelow(loader, X)")
        assertTrue("blur" in after.text && "draw" !in after.text, after.text)

        val why = s.op("why", "down(loader, blur)")
        assertTrue(why.success && "child(draw, blur)" in why.text, why.text)

        // Retract the recursive step mid-session: only direct children remain derived.
        val retracted = s.op("retract", "down(A, C) :- down(A, B), child(B, C).")
        assertTrue(retracted.success, retracted.message)
        assertTrue(retracted.relations.contains("down: 4 row(s)"), retracted.relations.toString())
        val shallow = s.op("query", "down(loader, X)")
        assertFalse("blur" in shallow.text || "draw" in shallow.text, shallow.text)
        assertTrue("mesh" in shallow.text, shallow.text)
        assertEquals(5, s.questions)
        assertEquals(5, s.keptUses)
    }

    @Test
    fun aRuleThatCannotBeSolvedIsRefusedAndTheSessionIsUnchanged() {
        val (info, s) = session()
        info.box("a", null)
        assertTrue(s.op("assert", "named(X) :- name(X, _).").success)
        val before = s.program()
        val bad = s.op("assert", "p(X) :- !q(X), box(X). q(X) :- !p(X), box(X).")
        assertFalse(bad.success, bad.message)
        assertEquals(before, s.program())
        assertTrue(s.op("query", "named(X)").text.contains("a"))
        assertFalse(s.op("retract", "nothing(x).").success)
        assertFalse(s.op("explode").success)
    }

    @Test
    fun ranAndErrorComeFromEachBoxsLastRun() {
        val (info, s) = session()
        val good = info.box("good", null)
        val bad = info.box("bad", good)
        info.box("never", good)
        afield.runtime.execution.ExecutionReports.publish(good, afield.app.protocol.ExecutionReport(good.id, "code", "r1", success = true))
        afield.runtime.execution.ExecutionReports.publish(bad, afield.app.protocol.ExecutionReport(bad.id, "code", "r1", stage = "failed", success = false, error = "boom"))
        val failed = s.op("query", "ran(X, failed), error(X, E)")
        assertTrue("bad" in failed.text && "boom" in failed.text && "good" !in failed.text, failed.text)
        assertTrue(s.op("query", "ran(good, ok)").text.contains("1 row") || s.op("query", "ran(good, R)").text.contains("ok"))
        // A box that never ran has no ran/2 row at all, so "not failed" must not be read as "ran fine".
        assertFalse(s.op("query", "ran(never, R)").text.contains("never"))
    }

    @Test
    fun theToolIsOfferedOnlyWithADocument() {
        val tools = ToolRegistry()
        registerBuiltInAgentTools(tools)
        assertTrue("DatalogSessionRequest" in tools.handlerNames())
        assertNull(DatalogSessions.of(ToolExecutionContext()))
    }
}
