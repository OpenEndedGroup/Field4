package afield.ai.tools

import afield.data.query.datalog.Datalog
import afield.data.query.datalog.DlException
import afield.data.query.datalog.addBoxGraph
import afield.data.query.datalog.whyNot
import afield.document.graph.Box
import afield.runtime.execution.ExecutionReports
import com.fasterxml.jackson.annotation.JsonClassDescription
import com.fasterxml.jackson.annotation.JsonPropertyDescription
import java.util.concurrent.ConcurrentHashMap

/**
 * A Datalog session AI4 keeps for the length of a conversation, over the document it is working in.
 *
 * The idea is from Carneiro Alves de Lima and Cabral Pinheiro, *Cache the Knowledge, Not Just the
 * Prompt: Dynamic Datalog as the Action Language for LLM Agents*
 * ([arXiv:2611.29709](https://arxiv.org/abs/2611.29709)): give an agent a REPL whose rules stay put and
 * whose derived facts stay current, and it defines a relation once and reuses it, where an agent
 * answering each question afresh in SQL or Python re-derives it every time.
 *
 * Two halves make up the model the agent asks:
 *
 *  - **The document**, re-read on every call through the same [addBoxGraph] that `Box.datalog(...)`
 *    uses, plus `ran(Id, ok|failed)` and `error(Id, Text)` from each box's last run. Nothing of it is
 *    kept, so a box added, renamed or reconnected between two calls shows up in the second answer.
 *  - **What the agent asserted** — rules and ground facts — held in one [Datalog] until it retracts
 *    them or resets. A rule retracted mid-session takes everything it derived with it on the next call.
 *
 * The engine is the existing one; nothing here evaluates. "Current" is by recomputation: each call
 * solves the snapshot plus the kept program from scratch, which for a document's few hundred boxes is
 * milliseconds.
 */
class DatalogSession(
    /** Adds the document's facts, as they are now, to a fresh model. Called once per operation. */
    private val document: (Datalog) -> Unit,
) {
    private val kept = Datalog()

    /** How many queries and proofs named a relation this session had kept — the paper's reuse measure. */
    var keptUses = 0
        private set
    var questions = 0
        private set

    /** The kept rules and facts, as source. */
    fun program(): String = kept.program()

    /** The document snapshot plus everything kept, ready to solve. */
    fun model(): Datalog {
        val d = Datalog()
        document(d)
        kept.rules.forEach { d.addRule(it) }
        kept.facts.forEach { (pred, relation) -> d.facts(pred, relation.rows()) }
        return d
    }

    /** Head predicates of the kept rules and facts. */
    fun keptRelations(): Set<String> = (kept.rules.map { it.head.pred } + kept.facts.keys).toSet()

    fun run(req: DatalogSessionRequest): DatalogSessionResult = try {
        when (req.op.trim().lowercase()) {
            "assert" -> assertProgram(req.program)
            "retract" -> {
                val n = kept.retract(req.program)
                if (n == 0) DatalogSessionResult(false, "Nothing to retract: no kept rule or fact matches. op = relations lists them.", text = kept.program())
                else DatalogSessionResult(true, "Retracted $n rule(s)/fact(s); what they derived is gone.", relations = relationLines(model()))
            }
            "query" -> {
                val used = noteQuestion(req.program)
                val rows = model().query(req.program)
                DatalogSessionResult(true, "${rows.rows.size} row(s)" + usedNote(used) + ".", text = rows.table(req.limit.coerceIn(1, 500)), usedKept = used)
            }
            "why" -> {
                val used = noteQuestion(req.program)
                val m = model()
                val proof = m.why(req.program)
                if (proof != null) DatalogSessionResult(true, "Holds" + usedNote(used) + ".", text = proof.render(), usedKept = used)
                else DatalogSessionResult(true, "Does not hold" + usedNote(used) + "; text says where it fails.", text = m.whyNot(req.program).render(), usedKept = used)
            }
            "relations" -> DatalogSessionResult(true, "${keptRelations().size} kept relation(s).", text = kept.program(), relations = relationLines(model()))
            "reset" -> { kept.reset(); DatalogSessionResult(true, "Session cleared; the document relations remain.") }
            else -> DatalogSessionResult(false, "Unknown op '${req.op}'. Use assert, retract, query, why, relations or reset.")
        }
    } catch (e: DlException) {
        DatalogSessionResult(false, "Datalog error: $e")
    } catch (e: RuntimeException) {
        DatalogSessionResult(false, "Datalog session failed: ${e.message ?: e.javaClass.simpleName}")
    }

    private fun assertProgram(source: String): DatalogSessionResult {
        val before = kept.program()
        kept.add(source)
        // A rule can parse and still be unsafe or unstratifiable together with what is kept; find out
        // now and leave the session as it was, rather than failing every later question.
        val m = try { model().also { it.solve() } } catch (e: DlException) {
            kept.retract(source)
            check(kept.program() == before) { "could not roll back" }
            return DatalogSessionResult(false, "Not kept, session unchanged. Datalog error: $e")
        }
        return DatalogSessionResult(true, "Kept. ${keptRelations().size} relation(s) in the session.", relations = relationLines(m))
    }

    private fun relationLines(m: Datalog): List<String> {
        val solution = m.solve()
        return keptRelations().sorted().map { pred -> "$pred: ${solution.rows(pred).size} row(s)" }
    }

    private fun noteQuestion(goal: String): List<String> {
        questions++
        val named = PREDICATE.findAll(goal).map { it.groupValues[1] }.toSet()
        val used = keptRelations().filter { it in named }.sorted()
        if (used.isNotEmpty()) keptUses++
        return used
    }

    private fun usedNote(used: List<String>) = if (used.isEmpty()) "" else ", using kept ${used.joinToString()}"

    private companion object {
        val PREDICATE = Regex("""!?\b([a-z_][A-Za-z0-9_]*)\s*\(""")
    }
}

/**
 * The live document's facts for a [DatalogSession]: [addBoxGraph] over [root], then `ran` and `error`
 * from each box's last run of `code`. Call it where the box graph may be read (the owner thread).
 */
fun Datalog.addDocumentForAgent(root: Box): Datalog {
    addBoxGraph(root)
    rowsOf("box").forEach { row ->
        val box = (if (root.isInsideInitialized()) root.inside.boxes[row[0]] else null) ?: return@forEach
        val report = ExecutionReports.latest(box, "code") ?: return@forEach
        fact("ran", box.id, if (report.success) "ok" else "failed")
        if (!report.success && report.error.isNotBlank()) fact("error", box.id, report.error.trim().take(400))
    }
    return this
}

/** Sessions by conversation: the document and, for a box chat, the box it is about. */
internal object DatalogSessions {
    private val sessions = ConcurrentHashMap<String, DatalogSession>()

    fun keyOf(ctx: ToolExecutionContext): String? {
        val graph = ctx.fieldGraph ?: return null
        return graph.info.filename + "#" + (ctx.focus?.box?.id ?: "document")
    }

    fun of(ctx: ToolExecutionContext): DatalogSession? {
        val graph = ctx.fieldGraph ?: return null
        val key = keyOf(ctx) ?: return null
        return sessions.computeIfAbsent(key) {
            DatalogSession { d -> graph.onOwnerThread { d.addDocumentForAgent(graph.info.root) } }
        }
    }

    /** Forget every session; tests use it. */
    fun clear() = sessions.clear()
}

@JsonClassDescription("A Datalog session kept for this conversation over the live document, re-read on every call: box(Id), name(Id, N), " +
    "child(Parent, Child), nested(Outer, Inner), frame(Id, X, Y, W, H), prop(Id, Key, Value), running(Id, Strand), ran(Id, ok|failed), " +
    "error(Id, Text). Rules and facts you assert stay until retracted, and what they derive follows the document, so define a relation once " +
    "and reuse it in later questions instead of re-deriving it. Use it for recursive or multi-box questions (what is downstream of a box, " +
    "which failing boxes feed another). Returns rows as a table (query), a proof or the reason it fails (why), or the kept relations with row " +
    "counts (assert, retract, relations). Fails, keeping the session unchanged, on a parse, safety or stratification error. " +
    "e.g. op = `assert`, program = `down(A, B) :- child(A, B). down(A, C) :- down(A, B), child(B, C).`; then op = `query`, " +
    "program = `down(L, X), name(L, \"loader\"), name(X, N)`.")
@AgentToolMeta("datalog", ToolExposure.DEFERRED, effects = [ToolEffect.READ_DOCUMENT, ToolEffect.AGENT_STATE])
data class DatalogSessionRequest(
    @JsonPropertyDescription("assert (keep rules/facts), retract (take them back), query (a goal, as the body of a rule), why (prove one fact or say why not), relations (list what is kept), reset.")
    val op: String,
    @JsonPropertyDescription("Datalog source for assert/retract; a goal for query/why, e.g. `leaf(X), name(X, N)`; empty for relations/reset.")
    val program: String = "",
    @JsonPropertyDescription("Most rows a query prints, 1 to 500.")
    val limit: Int = 100,
)

/** What [DatalogSessionRequest] answers. */
data class DatalogSessionResult(
    val success: Boolean,
    val message: String,
    /** A query's table, a proof or why-not tree, or the kept program. */
    val text: String = "",
    /** `pred: n row(s)` for each kept relation in the current model. */
    val relations: List<String> = emptyList(),
    /** Kept relations this question named. */
    val usedKept: List<String> = emptyList(),
) : SummarisesForToolLog {
    override fun toolLogSummary(): String = message
}

internal fun registerDatalogSessionTools(tools: ToolRegistry) {
    tools.register(DatalogSessionRequest::class.java, { it.fieldGraph != null }) { ctx, req ->
        DatalogSessions.of(ctx)?.run(req) ?: DatalogSessionResult(false, "No document in this conversation.")
    }
}
