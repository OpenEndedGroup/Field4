import afield.ai.tools.DatalogSession
import afield.ai.tools.DatalogSessionRequest
import afield.ai.tools.addDocumentForAgent

val session = DatalogSession { d -> d.addDocumentForAgent(thisBox.inside.root) }
fun turn(op: String, program: String = "") {
    val r = session.run(DatalogSessionRequest(op, program))
    println("$op: ${r.message}")
    if (r.text.isNotBlank()) println(r.text)
    r.relations.forEach { println("  $it") }
}

turn("assert", "down(A, B) :- child(A, B). down(A, C) :- down(A, B), child(B, C).")
turn("query", "down(L, X), name(L, \"loader\"), name(X, N)")
turn("assert", "leafBelow(A, X) :- down(A, X), !child(X, _).")
turn("query", "leafBelow(L, X), name(L, \"loader\"), name(X, N)")
turn("retract", "down(A, C) :- down(A, B), child(B, C).")
turn("query", "down(L, X), name(L, \"loader\"), name(X, N)")
println("questions ${session.questions}, reusing a kept relation ${session.keptUses}")
