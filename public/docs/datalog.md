# Datalog in a box

Which boxes run downstream of this one? Which two write the same property? A Field document is a
graph, and questions like these often need to follow its connections more than once.

Datalog gives you a way to ask them. State some facts, write rules that derive more facts, and the
engine follows those rules until it has the answers. Facts can come from Datalog text, Kotlin
collections, or the document you have open. For finding values by pattern inside an object, see
[Querying Object Graphs](graph_query.md).

## Facts, rules, and a question

A fact is a row. A rule reads `head :- body`, which you can say out loud as *head if body*.
Capitalised names are variables; lowercase names are constants, so `imports(app, ui)` and
`imports("app", "ui")` are the same fact.

<!--
FIELD_TEST
id: docs.datalog.modules
runner: backdoor-box
tags: [docs, datalog, inline-output]
timeoutSec: 90
waitSec: 2.0
expect:
  outputContains:
    - "app needs log, store, ui, util"
    - "does app need log? true"
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/datalog/modules.png" alt="the Kotlin box in the editor with two inline output strips wedged between its lines: one under the first println reading 'app needs log, store, ui, util', one under the last carrying 'modules that need log: 4' and 'does app need log? true'. Inside the triple-quoted string the #datalog marker is gold, rule heads are blue and the variables A, B and C are orange" capture="editor" outputs="inline" wait="4" padding="10" timeout="180" embed=true name="datalog-modules" w="900" h="420"}
:::static
val d = Datalog()
d.add(
    """
    #datalog
    % which module pulls in which
    imports(app, ui).    imports(app, store).
    imports(ui, util).   imports(store, util).  imports(util, log).

    needs(A, B) :- imports(A, B).
    needs(A, C) :- needs(A, B), imports(B, C).
""",
)

println("app needs " + d.query("needs(app, X)").column("X").joinToString(", "))
println("does app need log? " + d.ask("needs(app, log)"))
println("modules that need log: " + d.query("needs(A, log)").size)
```

Answers land beside the line that asked: edit a rule, run, read. Two rules for `needs`, read as
alternatives: `app` needs whatever it imports, and it needs whatever *that* needs. Nothing says how
far to follow the chain, and nothing has to.

The `#datalog` on the first line is a marker the editor looks for; the parser ignores it. Leave it
out and the program still runs. Put it in and the region lights up, which the last section covers.

## The answer is a fixpoint

`query` runs one goal. `solve` hands back the whole model: every relation, with every fact the
rules can derive.

<!--
FIELD_TEST
id: docs.datalog.fixpoint
runner: backdoor-box
tags: [docs, datalog, tohtml]
timeoutSec: 60
waitSec: 1.5
expect:
  outputContains:
    - "facts in 2 relations"
    - "path"
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/datalog/fixpoint.png" alt="the main output channel: a heading reading '16 facts in 2 relations' over a three-column table of relation, arity and rows, listing edge at arity 2 with 4 rows and path at arity 2 with 12" wait="1.5" wait-output=true wait-output-kind=display wait-output-channel="main" capture="box" embed=true name="datalog-fixpoint" w="760" h="260"}
:::static
val d = Datalog()
d.add(
    """
    #datalog
    edge(a, b). edge(b, c). edge(c, d). edge(d, b).
    path(X, Y) :- edge(X, Y).
    path(X, Z) :- path(X, Y), edge(Y, Z).
""",
)

display("main", d.solve())
```

Four stated edges produce twelve paths. The cycle `b → c → d → b` makes those three nodes mutually
reachable, including each from itself. The rules still stop: they can only combine values that are
already there, so after a few rounds there is nothing new to add.

## Why a fact is there

`why` shows how a fact was derived: which rules fired, and which stated facts they started from.

<!--
FIELD_TEST
id: docs.datalog.why
runner: backdoor-box
tags: [docs, datalog, tohtml]
timeoutSec: 60
waitSec: 1.5
expect:
  outputContains:
    - "why path(a, d)"
    - "edge(c, d)"
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/datalog/why.png" alt="a derivation tree headed 'why path(a, d)', indented by arrow glyphs: path(a, d) from the recursive clause, then path(a, c) from the same clause, then path(a, b) from the base clause, and at the leaves edge(a, b), edge(b, c) and edge(c, d), each tagged [fact]. Every interior node carries the rule that fired it in brackets" wait="1.5" wait-output=true wait-output-kind=display wait-output-channel="main" capture="box" embed=true name="datalog-why" w="760" h="260"}
:::static
val d = Datalog()
d.add(
    """
    #datalog
    edge(a, b). edge(b, c). edge(c, d). edge(d, b).
    path(X, Y) :- edge(X, Y).
    path(X, Z) :- path(X, Y), edge(Y, Z).
""",
)

display("main", d.why("path(a, d)"))
```

Each line names the rule that produced it, and the leaves are facts you stated. Cycles are fine:
`path(a, a)` in the graph above gets a finite proof too.

A proof runs through an aggregate as well. A fact derived through `count` or `sum` lists the rows
that contributed to it and the arithmetic that combined them:

```diffstatic {data-lang=text}
payroll(sales, 300)   [payroll(D, S) :- dept(D), S = sum P : { emp(_1, D, P) }]
    dept(sales)   [fact]
    S = sum P : { emp(_1, sales, P) }   [aggregate: sum over 2 tuples = 300]
        emp(ada, sales, 100)   [fact; contributes P = 100]
        emp(bob, sales, 200)   [fact; contributes P = 200]
```

`min` and `max` label the tuple that was the extreme, and keep the rest of the group in the proof
too, because "nothing bigger exists" is half of what the answer means. A group is capped at 24 lines
of display; the value is always computed over the whole of it. A negated body literal appears as its
own step, since "no such fact" is often the reason a rule fired.

## Why one is not

An empty result gives no reason, so `whyNot` runs the query one goal at a time and names the goal
where the answers ran out.

```diffstatic {data-lang=text}
whynot cell(C, V), V > 5, colour(C, red)   no answers
     1  cell(C, V)      3 answers
     2  V > 5           1 answer
     3  colour(C, red)  0 answers   <- nothing survives here
    a binding that got this far: C = a3, V = 10
```

Ask about a single derived fact and it does the same walk once per rule that could have produced it,
with the head's constants filled in, and puts the attempt that got furthest first:

```diffstatic {data-lang=text}
whynot path(a, e)   not in the model; 2 rule(s) could have produced it
  via path(X, Z) :- path(X, Y), edge(Y, Z)
       1  path(a, Y)  3 answers
       2  edge(Y, e)  0 answers   <- nothing survives here
      a binding that got this far: Y = b
  via path(X, Y) :- edge(X, Y)
       1  edge(a, e)  0 answers   <- nothing survives here
```

`whyNot` tells apart three causes that look the same in an empty result: a goal with no matching
rows, a predicate nothing defines, and a test written before the goal that binds its variable. The
last is reported as "not evaluable this early", because the fix is to reorder the rule rather than
to look for missing data.

## Facts from Kotlin objects

`facts` takes Kotlin objects and a projection, so the rules can run over whatever you already have
in the box. Negation and aggregation are both available, with the usual condition: they need the
relations they read to be finished first, so a rule may not negate or aggregate over something that
depends on itself. The engine checks and says so by name if you try.

<!--
FIELD_TEST
id: docs.datalog.takes
runner: backdoor-box
tags: [docs, datalog, tohtml]
timeoutSec: 60
waitSec: 1.5
expect:
  outputContains:
    - "footage(S, Total, Best)"
    - "insert"
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/datalog/takes.png" alt="two stacked output channels. The main one, headed '?- footage(S, Total, Best) (3 rows)', tabulates close 41 4, insert 19 2 and wide 80 5: one row per shot, not per take. The reshoot channel below it, headed '?- reshoot(S) (1 row)', holds the single answer insert" wait="1.5" wait-output=true wait-output-kind=display wait-output-channel="main" capture="box" embed=true name="datalog-takes" w="760" h="330"}
:::static
data class Take(val clip: String, val shot: String, val seconds: Int, val rating: Int)

val takes = [
    Take("a017", "wide", 42, 5),
    Take("a018", "wide", 38, 2),
    Take("a021", "close", 19, 4),
    Take("a022", "close", 22, 3),
    Take("a030", "insert", 8, 2),
    Take("a031", "insert", 11, 1),
]

val d = Datalog()
d.facts("take", takes) { [it.clip, it.shot, it.seconds, it.rating] }
d.facts("shot", [["wide"], ["close"], ["insert"]])
d.add(
    """
    #datalog
    covered(S) :- take(_, S, _, R), R >= 4.
    reshoot(S) :- shot(S), !covered(S).
    footage(S, Total, Best) :- shot(S),
        Total = sum Sec : { take(_, S, Sec, _) },
        Best  = max R   : { take(_, S, _, R) }.
""",
)

display("main", d.query("footage(S, Total, Best)"))
display("reshoot", d.query("reshoot(S)"))
```

An aggregate groups by whichever of its variables the enclosing rule has already bound. `shot(S)`
binds `S` before the aggregate runs, so `sum Sec : { take(_, S, Sec, _) }` totals one shot at a
time. Take `shot(S)` out and you get one number for the whole table.

`_` is a hole, and each one is separate: `take(_, S, Sec, _)` means *some* take of this shot, not a
take whose clip and rating are equal. Under `!` a hole is existential, so `!covered(S)` and
`!child(_, X)` both mean "no row matches".

## Facts that change while the box is running

When an input describes the complete current state, use
[`replaceFacts`](reference/languages.md#datalog-kt--datalog--replacefacts) to replace the base rows
of one relation. Any rows missing from the new snapshot are removed. Rules and other relations
stay in the model, and repeating the same set of rows reuses the solved model.

This example takes away the last link in a two-link route. The recursive answer and its proof both
change.

```diffstatic {data-lang=kotlin}
val model = Datalog()
model.add(
    """
    reach(A, B) :- link(A, B).
    reach(A, C) :- reach(A, B), link(B, C).
    """,
)

model.replaceFacts("link", [["console", "relay"], ["relay", "screen"]])
println(model.why("reach(console, screen)")?.render())

model.replaceFacts("link", [["console", "relay"]])
println(model.why("reach(console, screen)")?.render() ?: "Screen unreachable")
```

In [Watch a route change](mqtt.md#watch-a-route-change), an MQTT callback supplies these
snapshots, and the same model drives a live diagram. An empty snapshot clears the base rows.
The method validates every row's column count before installing a snapshot.

## The document is a database

`Box.datalog(...)` loads the graph you are looking at. Boxes, names, edges, nesting, frames and
scalar properties all arrive as relations:

<!--
FIELD_TEST
id: docs.datalog.schema
runner: backdoor-box
tags: [docs, datalog, tohtml]
timeoutSec: 60
waitSec: 1.5
expect:
  outputContains:
    - "child(Parent, Child)"
    - "prop(Id, Key, Value)"
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/datalog/schema.png" alt="a two-column table headed 'what a Field document looks like as facts', pairing each relation with the thing it has one row per: box(Id) every live box, name(Id, Name) a display name where there is one, child(Parent, Child) a graph edge in the direction execution flows, nested(Outer, Inner), frame(Id, X, Y, W, H) position and size, prop(Id, Key, Value) one scalar property, running(Id, Strand) a strand currently executing" wait="1.5" wait-output=true wait-output-kind=display wait-output-channel="main" capture="box" embed=true name="datalog-schema" w="760" h="290"}
:::static
display("main", dlBoxRelationTable())
```

Which makes the recursive questions about a document short. Here the graph is built in the box so
the answer is reproducible, but `thisBox.datalog(program)` runs the identical rules against the
document you have open:

<!--
FIELD_TEST
id: docs.datalog.document
runner: backdoor-box
tags: [docs, datalog, tohtml]
timeoutSec: 60
waitSec: 1.5
expect:
  outputContains:
    - "downstream(loader, X)"
    - "shader"
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/datalog/document.png" alt="two output channels over the six-box toy document. The main one, '?- downstream(loader, X), name(X, N) (3 rows)', lists draw, mesh and shader, draw among them although it hangs two edges below loader. The leaves channel, '?- leaf(X), name(X, N) (3 rows)', lists draw, notes and shader" wait="1.5" wait-output=true wait-output-kind=display wait-output-channel="main" capture="box" embed=true name="datalog-document" w="760" h="380"}
:::static
fun boxNamed(id: String, name: String, parent: Box?): Box {
    val b = Box(id)
    b.name = name
    if (parent != null) {
        parent.children.add(b)
        b.parents.add(parent)
    }
    return b
}

val root = boxNamed("root", "document", null)
val loader = boxNamed("loader", "loader", root)
val mesh = boxNamed("mesh", "mesh", loader)
val shader = boxNamed("shader", "shader", loader)
val draw = boxNamed("draw", "draw", mesh)
val notes = boxNamed("notes", "notes", root)

val d = Datalog()
d.addBoxGraph(root)
d.add(
    """
    #datalog
    downstream(A, B) :- child(A, B).
    downstream(A, C) :- downstream(A, B), child(B, C).
    leaf(X) :- box(X), !child(X, _).
""",
)

display("main", d.query("downstream(loader, X), name(X, N)"))
display("leaves", d.query("leaf(X), name(X, N)"))
```

The graph is read once, as a snapshot, so an answer describes the document as it was when you
asked. Build a new `Datalog` to refresh it.

## Any object graph

`addBoxGraph` knows about boxes. For any other Kotlin object, `addObjectGraph` walks it the way
[`graphPaths`](graph_query.md) does and turns every slot it visits into facts. A `graphPaths`
pattern can address slots but cannot follow an edge repeatedly, or notice that two paths lead to
the same object; Datalog supplies both.

`addObjectGraph` gives `slot`, `link`, `segment`, `depth`, `at`, `value`, `type` and `writable`;
`dlObjectGraphRules` adds `alias`, `reaches`, `unreached` and `leaf` on top. In `at(Path, ObjectId)`
every non-scalar value gets a number by identity, so two paths that reach the same object share a
number, and `alias` is `at` joined with itself:

<!--
FIELD_TEST
id: docs.datalog.object_graph
runner: backdoor-box
tags: [docs, datalog, graphquery, tohtml]
timeoutSec: 90
waitSec: 2.0
expect:
  outputContains:
    - "alias(A, B)"
    - "spare"
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/datalog/object_graph.png" alt="two output channels. The main one, '?- alias(A, B) (2 rows)', pairs carrier with spare and spare with carrier: the two names the walk found for one oscillator. The settable channel, '?- reaches(carrier, P), writable(P) (2 rows)', lists the paths carrier/freq and carrier/gain" wait="1.5" wait-output=true wait-output-kind=display wait-output-channel="main" capture="box" embed=true name="datalog-object-graph" w="760" h="420"}
:::static
class Osc(var freq: Float, var gain: Float, val label: String)
class Rig(val carrier: Osc, val modulator: Osc, val spare: Osc, var title: String)

// carrier and spare are one oscillator under two names. Nothing in the type says so.
val shared = Osc(220f, 0.8f, "shared")
val rig = Rig(shared, Osc(440f, 0.2f, "mod"), shared, "rig")

val d = Datalog()
d.addObjectGraph(rig)
d.add(dlObjectGraphRules)

display("main", d.query("alias(A, B)"))
display("settable", d.query("reaches(\"carrier\", P), writable(P)"))
```

`alias` finds the two names for one oscillator. It compares identity, not equality, so two separate
oscillators with the same settings would not match.

The second answer lists every settable slot anywhere below `carrier`, which takes the recursive
step a `graphPaths` pattern cannot express.

Narrow the walk with a `graphPaths` pattern: `addObjectGraph(rig, "carrier/*")` loads one level,
and a literal prefix is much cheaper than `**`, which walks everything.

For a document, use `addBoxGraph` anyway: its `child`, `nested`, `frame` and `prop` relations are
what you want to ask about, where a walk of a `Box` object turns up every internal field it has.

## Drawing what it derived

Query results are rows of values you can use elsewhere in Field. Here the rules separate stated
edges from the ones that follow, and the drawing gives each set a different weight:

<!--
FIELD_TEST
id: docs.datalog.reachability_figure
runner: backdoor-box
tags: [docs, datalog, fline]
timeoutSec: 90
waitSec: 1.5
expect:
  outputContains:
    - "8 stated edges, 34 implied by them"
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/datalog/reachability.png" alt="seven yellow diamond nodes numbered 0 to 6 around an ellipse. Eight thick yellow lines are the stated edges, the ring 0-1-2-3-4 back to 0, plus the branch 1-5-6 rejoining at 2. Behind them a dense haze of thin blue-grey lines joins almost every other pair of nodes: the implied edges, outnumbering the stated ones four to one" wait="1.5" capture="box" open-outputs="true" embed=true name="datalog-reachability" w="760" h="430"}
:::static
val links = [0 to 1, 1 to 2, 2 to 3, 3 to 4, 4 to 0, 1 to 5, 5 to 6, 6 to 2]

val d = Datalog()
d.facts("edge", links.map { [it.first, it.second] })
d.add(
    """
    #datalog
    path(X, Y) :- edge(X, Y).
    path(X, Z) :- path(X, Y), edge(Y, Z).
    implied(X, Y) :- path(X, Y), !edge(X, Y), X != Y.
""",
)

val n = 7
fun at(i: Int): Vec2 {
    val a = i * 2.0 * PI / n - PI / 2
    return vec(340.0 + 300.0 * cos(a), 170.0 + 135.0 * sin(a))
}
fun link(a: Int, b: Int, c: Vec4, t: Double) = fline {
    val p = at(a)
    val q = at(b)
    moveTo(p.x, p.y)
    lineTo(q.x, q.y)
    color = c
    thickness = t
}
fun dot(i: Int) = fline {
    val p = at(i)
    val r = 5.0
    moveTo(p.x - r, p.y)
    lineTo(p.x, p.y - r)
    lineTo(p.x + r, p.y)
    lineTo(p.x, p.y + r)
    close()
    filled = true
    color = vec(0.98, 0.86, 0.30, 1.0)
}
// Node numbers, set just outside the ring so an edge never runs through one. Glyphs move with
// FLine.transform, which carries the cubic handles; nudging a node's point alone smears the letter.
fun label(i: Int): List<FLine> {
    val a = i * 2.0 * PI / n - PI / 2
    val p = at(i)
    val layout = layoutText("$i", typeface("Monospaced", 22.0))
    val dx = p.x + 26.0 * cos(a) - layout.advanceWidth / 2.0
    val dy = p.y + 26.0 * sin(a) + 8.0
    return layout.toFLines(color = vec(0.72, 0.78, 0.86, 1.0), thickness = 0.0, filled = true, stroked = false).map {
        line ->
        line.transform { q -> vec(q.x + dx, q.y + dy, q.z) }
    }
}

val implied = d.query("implied(X, Y)").rows.map {
    link((it[0] as Long).toInt(), (it[1] as Long).toInt(), vec(0.45, 0.70, 0.98, 0.20), 1.0)
}
val direct = links.map { link(it.first, it.second, vec(0.98, 0.86, 0.30, 1.0), 2.0) }

println("${links.size} stated edges, ${implied.size} implied by them")
val labels = (0 until n).flatMap { label(it) }
lines(implied + direct + (0 until n).map { dot(it) } + labels, w = 700.0, h = 350.0, fitToSize = true)
```

Eight edges, thirty-four consequences. The faint lines are what `implied` derived, and the rule
that made them is the third line of the program. Its `X != Y` drops self-reachability, which the
cycle `0 → 1 → 2 → 3 → 4 → 0` would otherwise contribute for every node on it.

## A box that is Datalog

Set a box's main language to Datalog (`Set Main Language: Datalog` in the command palette) and its
children hold programs instead of Kotlin. A Datalog box accumulates: running a fragment merges it
into that box's program and prints what the fragment asked for, so you can write a rule, run it,
write a query underneath, and run just that line. Re-running the whole box is safe, because
identical rules are merged rather than appended.

A bare non-ground atom on its own is read as a question, so `over(C).` asks rather than failing as
a fact with a variable in it. Lines beginning with `#` are session commands.

No Kotlin at all in one of these. The box below is a Datalog box, and this is its whole contents:

```diffstatic_runner {data-lang=datalog screenshot="assets/datalog/box.png" alt="a Datalog box in the editor: a grey comment line, three cell facts, the rule over(C) :- cell(C, V), V > 5, and the bare goal ?- over(C). Below the last line an inline output strip repeats the goal and gives a one-column table whose single answer is a3" capture="editor" outputs="inline" wait="4" wait-output=true wait-output-kind="all" padding="10" timeout="240" embed=true name="datalog-box" w="900" h="360"}
:::static
% a spreadsheet's worth of cells, and one rule about them
cell(a1, 3). cell(a2, 4). cell(a3, 10).

over(C) :- cell(C, V), V > 5.

?- over(C).
```

Run a `#why` next to it and the box answers with the derivation rather than the row:

```diffstatic_runner {data-lang=datalog screenshot="assets/datalog/box_why.png" capture="editor" outputs="inline" wait="4" wait-output=true wait-output-kind="all" padding="10" timeout="240" name="datalog-box-why" w="900" h="300" embed=true}
:::static
cell(a1, 3). cell(a3, 10).
over(C) :- cell(C, V), V > 5.

#why over(a3)
```

The session commands are `#help`, `#boxes` (load the live document into the base relations),
`#relations`, `#facts <relation>`, `#program`, `#why <goal>`, `#whynot <goal>` and `#reset`. A `#why`
about a fact that is not there points you at `#whynot`, which is where you wanted to be.

## A session AI4 keeps

Ask AI4 a series of related questions about your document and it can keep a Datalog model around
for the length of the conversation, using the tool `DatalogSessionRequest`.
The document relations above are read again on every call, with two more from each box's last
run: `ran(Id, ok)` or `ran(Id, failed)`, and `error(Id, Text)` for a failed one. Rules and facts
the agent asserts stay until it retracts them. So a relation defined to answer the first question
is still there for the second, and its rows follow the document. A box connected between two
questions shows up in the second answer without the rule being asserted again.

The operations are `assert`, `retract`, `query`, `why` (a derivation, or the narrowing walk when the
fact does not hold), `relations` (names of the stored relations and their current row counts) and `reset`. An
assert that would leave the program unsafe or unstratifiable is refused and the session stays as
it was. Retracting a rule takes what it derived with it. Each chat focused on a box has its own
session, and the document chat has one more.

The idea comes from Carneiro Alves de Lima and Cabral Pinheiro,
[*Cache the Knowledge, Not Just the Prompt: Dynamic Datalog as the Action Language for LLM Agents*](https://arxiv.org/abs/2611.29709).
Their agents reused a kept relation in 179 of 180 cases, and agents working in SQL or Python wrote
23–82% more output tokens for the same chains of questions. Field's version recomputes the model
on each call rather than maintaining it incrementally. For a document's few hundred boxes that
takes milliseconds.

Keeping a session carries a cost as well. Here are the round and token counts for four related
questions about a document asked in one conversation, through `agent-task` on OpenAI
`gpt-6.1-sol`, with the tool offered and with it withheld (`--withhold DatalogSessionRequest`).
Each document is a tree under `loader` and a second root. The 400 and 1000 box documents are mostly text frames, because a code box starts its
own Kotlin REPL and about 250 of them filled Field's 8 GB heap.

| document | tool | rounds | input tokens | output tokens |
| --- | --- | --- | --- | --- |
| 9 boxes | session | 8, 8 | 216k, 215k | 600, 605 |
| 9 boxes | withheld | 4, 3 | 143k, 123k | 232, 206 |
| 60 boxes | session | 7 | 225k | 786 |
| 60 boxes | withheld | 1 | 100k | 720 |
| 400 boxes | session | 7, 7 | 324k, 295k | 1048, 1384 |
| 400 boxes | withheld | 5, 5 | 222k, 223k | 932, 1103 |
| 1000 boxes | session | 7, 6 | 254k, 209k | 1254, 1019 |
| 1000 boxes | withheld | 5, 5 | 701k, 238k | 1093, 1141 |

Every run answered every question correctly. With the session the model defined a relation once
and named it again in most later queries. Without it, the model used `ListBoxesRequest`, from 60
boxes on together with a [tool program](ai4_tools.md#many-calls-at-once) that walks the listing in
JavaScript, which is the Python agent of the paper. Only at 1000 boxes did the session use fewer
input tokens, and only in one of the two pairs. AI4 therefore keeps the tool available by name and loads it when a question needs it. These are a few runs on one model, on questions chosen to need
recursion.

[Keeping a Datalog session](ai4_tools.md#keeping-a-datalog-session) shows the calls and what they
return.

## Rules that decide when notes play

A program can also be a score. Write `event(Instrument, Note, Velocity, T)` rules, where `T` is a
step on a sixteen-step bar, and `rhythm()` turns the program into a Pat pattern. You can play or
render it with the [pattern language](pattern_language.md), or show it on a piano roll. The idea
comes from [Dogalog](https://github.com/danja/dogalog) (MIT), which asks a Prolog engine what
plays at each step.

The rules below play a Euclidean kick, bring the snare in at bar 1 and the hats at bar 2, and pick
a lead line out of a pentatonic scale:

<!--
FIELD_TEST
id: docs.datalog.rhythm
runner: backdoor-box
tags: [docs, datalog, audio]
timeoutSec: 90
waitSec: 2.0
expect:
  outputContains:
    - "kick   x...x...x...x..."
    - "snare  ....x.......x..."
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/datalog/rhythm.png" alt="the box output: four bars of a step grid as monospace text. Every bar has a kick at steps 0, 4, 8 and 12 and a lead on five evenly spread steps; from bar 1 a snare sits on steps 4 and 12, and from bar 2 a hat fills every odd step" wait="1.5" wait-output=true wait-output-kind=display wait-output-channel="main" capture="box" embed=true name="datalog-rhythm" w="760" h="520"}
:::static
val song = datalog(
    """
    event(kick, 36, 100, T)  :- euc(T, 4, 16, 0).
    event(snare, 38, 90, T)  :- within(T, 16, 64), every(T, 8, 4).
    event(hh, 42, 45, T)     :- within(T, 32, 64), every(T, 2, 1).
    event(lead, N, 80, T)    :- euc(T, 5, 16, 2), D = (T div 3) mod 5,
                                scale(48, minor_pent, D, 1, N).
""",
)
val r = song.rhythm()
val grids = (0L until 4L).joinToString("\n\n") { "bar $it\n" + r.grid(it) }
println(grids)
markdown("main", "```text\n$grids\n```")
```

To hear it, add `showPatAudio(r.pattern(), cycles = 4, cps = 0.5)`, which renders four bars and
puts a player in the box. Here are the four bars through Pat's built-in synth voice: the snare
enters at two seconds and the hats at four.

```diffstatic_runner {data-lang=kotlin audio="assets/datalog/rhythm-song.wav" audio-spec="song" audio-renderer="afield.data.query.datalog.DatalogRhythmSoundDocs" embed=true hidden=true name="datalog-rhythm-song-audio"}
// Offline-rendered by DatalogRhythmSoundDocs.renderWav("song"): the rules above, through patRenderStereo.
```

The same rules with Dirt sample names (`bd`, `sn`, `hh`, and `arpy` for the lead, pitched by
`speed`) play through the Dirt-Samples instead:

```diffstatic_runner {data-lang=kotlin audio="assets/datalog/rhythm-song-dirt.wav" audio-spec="song-dirt" audio-renderer="afield.data.query.datalog.DatalogRhythmDirtDocs" requires="dirt-samples" embed=true hidden=true name="datalog-rhythm-song-dirt-audio"}
// Offline-rendered by DatalogRhythmDirtDocs.renderWav("song-dirt"): the rules through real Dirt-Samples.
```
`r.pattern()` is an ordinary `PatPattern<String>`. Each note's value is its instrument: a drum
name (`kick`, `bd`, `sd`, `hh`, ...) keeps its drum voice, and any other name is pitched by its
`Note`. Velocity becomes `gain` (100 is 1.0).

The time predicates are facts that Field fills in for each bar:

| predicate | true when |
| --- | --- |
| `step(T)` | `T` is a step of the bar being played |
| `bar(T, B)`, `pos(T, P)` | `B` is `T`'s bar and `P` its step within the bar |
| `euc(T, K, N, R)` | `T mod N` is an onset of `K` pulses spread over `N` steps, rotated right by `R` (the same figure as `euclid(K, N, R)`) |
| `every(T, N, O)` | `T mod N = O` |
| `within(T, A, B)` | `A <= T < B`, for sections: `within(T, 64, 128)` is bars 4 to 7 |
| `scale(Root, Name, D, Oct, Note)` | `Note` is degree `D` of the scale, `Oct` octaves up; degrees past the top carry into the next octave |
| `chord(Root, Quality, I, Note)` | `Note` is the `I`th note of the chord |

Scales are `major`, `minor`, `dorian`, `major_pent`, `minor_pent`, `blues` and `chromatic`; chord
qualities are `major`, `minor`, `dim`, `aug`, `sus4`, `maj7`, `min7` and `dom7`. A chord is one
row per note rather than a list, so leaving the index blank strikes them all:
`event(pad, N, 70, T) :- every(T, 16, 0), chord(57, min7, _, N).` Write the numbers in `euc`,
`every`, `within`, `scale` and `chord` as constants: the rows are made for the values the program
names, and a variable there is an error rather than a guess.

Each bar is solved on its own, along with the bar before it, so a rule can look back across the
barline. This one crashes on the downbeat after a bar that ended on a snare:

```diffstatic {data-lang=text}
event(crash, 49, 100, T) :- pos(T, 0), P = T - 1, event(snare, _, _, P).
```

Nothing further back than one bar is visible. The pattern rereads the program for each bar it has
not played yet, so `r.rules("...")` swaps in new rules and the next bar plays them, without
restarting anything. `r.why("event(kick, 36, 100, 20)")` explains a note the way `#why` explains a fact, with
`euc(20, 4, 16, 0)` as the fact underneath it. Open the
[starting point](agent_transcripts.md#datalog_rhythm_rules) to try the rules in a document.

??? aside "Why each bar is solved bottom-up"
    Dogalog asks Prolog, top-down, whether anything sounds at step `T`, one step at a time. A
    Datalog fixpoint needs a finite domain instead, and one bar plus a bar of lookbehind is 32 steps,
    so each bar is solved whole and memoised. That is also the question the scheduler asks: Pat
    queries a cycle ahead of the audio, in any order and any number of times, and must get the same
    answer every time. The cost is recursion through time: a rule sees one bar back and no further.
    `DatalogRhythmTest` pins the exact grids for the Euclidean kick, the pentatonic line, an
    arpeggio, a `within` section and the cross-bar fill, and renders a bar to check that sound lands
    on the derived steps.

### Rules that listen to the drawing

The facts a rhythm reads can come from the [drawing layer](drawing_and_notation.md). Draw a rectangle, name it
`drums`, and read it as sixteen steps across and three lanes down. Every mark inside it becomes a
fact `hit(P, Voice, Mark)`: `P` is the step its left edge starts in, `Voice` the lane it sits in, and
`Mark` its name (or its id, if it has none). One rule turns the hits into notes; `pos(T, P)` places a
step of the bar in every bar:

```diffstatic {data-lang=kotlin}
val drums = notation.space("drums", x = 0.0..16.0, y = 0.0..3.0)
val r = datalog(
    """
    event(V, 36, 100, T) :- hit(P, V, _), pos(T, P).
    event(hh, 42, 40, T) :- every(T, 2, 1), pos(T, P), span(hh, A, B, _), P >= A, P < B.
    """,
).rhythm()
    .notationHits(drums, ["kick", "snare", "hh"])
patSynth(r.pattern(), cps = 0.5)
```

Launch the box and it plays through Field's voices. The drawing is read again for every bar, so a
mark drawn, moved or erased in `drums` is heard in the next bar while the box keeps playing. A mark
wider than one step is also `span(Voice, A, B, Mark)`, covering steps `A` up to `B`; the second rule
uses a long mark in the hat lane as a gate, playing off-beat hats wherever it reaches.

`why` names the mark a note came from:

```diffstatic {data-lang=text}
event(snare, 36, 100, 4)   [event(V, 36, 100, T) :- hit(P, V, _1), pos(T, P)]
    hit(4, snare, "n4.1")   [fact]
    pos(4, 4)   [fact]
```

Use `r.facts("name") { rows }` to read any relation live from a slider, sensor or another box.
Field compares the rows by value and solves the bar again only when they change. The function runs
on the note-scheduling thread, ahead of the audio, so it should only read.
Open the [starting point](agent_transcripts.md#datalog_rhythm_drawn) to draw a bar and play it.

## The editor knows the language

A Kotlin string whose first line is `#datalog` is an embedded region, in the same way `#stacksl`
and `#petri` regions work ([Language Extensions](language_extensions.md)). Rule heads are coloured
differently from the same predicate used in a body, variables differently from constants, and
hovering a predicate reports its arity and how many clauses define it. Completion offers the
program's own predicates first, then the builtins and the box-graph relations.

```diffstatic_runner {data-lang=kotlin capture="ui" region="editor" screenshot="assets/datalog/region.png" alt="eleven lines of Kotlin in the editor, the middle eight of them inside a triple-quoted string that opens with a gold #datalog. Within the region the rule heads needs, busy and orphan are blue while the same imports predicate is blue where it heads a fact and plain white inside a rule body; variables are orange, constants white, and the aggregate keyword count is violet" wait="0" timeout="120" embed=true hidden=true name="datalog-region"}
ui.eval(
    "var s=document.createElement('style');s.textContent='.tick_text.ok{display:none !important}';document.head.appendChild(s);return 'setup';",
)
ui.openEditor(id)
ui.pause(700)
// Set the model rather than typing it: the region only exists once its closing triple quote does,
// and a half-typed literal has nothing to highlight.
ui.eval(
    "var q = String.fromCharCode(34).repeat(3);" +
        "var code = ['val d = Datalog()', 'd.add(' + q, '#datalog'," +
        " '% which module pulls in which', 'imports(app, ui).  imports(ui, util).'," +
        " 'needs(A, B) :- imports(A, B).', 'needs(A, C) :- needs(A, B), imports(B, C).'," +
        " 'busy(M, N) :- imports(M, _), N = count : { needs(M, _) }.'," +
        " 'orphan(M) :- imports(_, M), !imports(M, _).', q + ')'," +
        " 'display(' + q.slice(0,1) + 'main' + q.slice(0,1) + ', d.query(' + q.slice(0,1) + 'needs(app, X)' + q.slice(0,1) + '))'].join('\\n');" +
        "window.globalEditor.getModel().setValue(code); return 'set';",
)
ui.pause(1500)
```

Diagnostics inside a region are lexical only: unbalanced brackets, an unterminated string, a clause
with no `.`. The rules in "What it refuses" below are checked when the program runs.

Rest the cursor on a statement and the note beside it answers from the box's model: a rule says how
many facts its body derives there and draws them as a table, a query shows its answers, and a fact says
whether it is in the model and which rules read its relation. A rule edited since it last ran is
reported as not in the model, and no directive is ever run for a note — see
[Line notes](language_extensions.md#line-notes).

## Allocating registers

Let’s use Datalog to allocate a compiler’s registers. First we find where the value of each
variable will be needed again (where it is *live*). That calls for a fixpoint, repeating
the rules until no new facts emerge. Then we allocate registers with a linear scan,
making one decision per instruction. That’s harder, since Datalog has no imperative loops. Max Bernstein and Yannis
Smaragdakis wrote both halves in Soufflé ([Linear scan register allocation in
Datalog](https://bernsteinbear.com/blog/lsra-datalog/)); this section rewrites their program for
Field's engine and draws what each half derives.

The input is the example from Wimmer and Franz's 2010 paper, as the post encodes it: seventeen
instructions, with each definition numbered before its uses, a loop from
instruction 12 back to 3, and two registers for seven variables. Instructions are facts. The rules
find the basic blocks, run liveness backwards over the flow, and turn each variable's live
instructions into one interval:

<!--
FIELD_TEST
id: docs.datalog.lsra_intervals
runner: backdoor-box
tags: [docs, datalog, fline]
timeoutSec: 120
waitSec: 2.0
expect:
  outputContains:
    - "4 blocks, 7 intervals"
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/datalog/lsra_intervals.png" alt="a Gantt chart of the seven variables r10 to r16 against instructions 0 to 16, over four shaded bands labelled B1 to B4 for the basic blocks, with an orange arc labelled 12 to 3 for the loop's back edge from the end of B3 to the start of B2. Each variable is a yellow bar from where it is defined to its last use, dotted at every instruction where it is live on entry; r10 runs from 0 to 14 and r12 from 3 to 14, with r12's dots missing from 9 to 12" wait="2" capture="box" open-outputs="true" embed=true name="datalog-lsra-intervals" w="760" h="380"}
:::static
val d = Datalog()
d.add(
    """
    #datalog
    % the Wimmer 2010 example: uses and defs per instruction, then control flow
    var_def(0, r10). var_def(1, r11). var_def(3, r12). var_def(4, r13).
    var_def(9, r14). var_def(11, r15). var_def(15, r16).
    var_use(2, r11). var_use(5, r13). var_use(8, r12). var_use(8, r13). var_use(10, r13).
    var_use(12, r14). var_use(12, r15). var_use(14, r10). var_use(14, r12). var_use(16, r16).
    jump(2, 3). jumpi(6, 7, 13). jump(12, 3). ret(16).
    last_insn(16).

    % instructions, the flow between them, and basic blocks
    insn(0).
    insn(N) :- insn(M), last_insn(L), M < L, N = M + 1.
    branch(I) :- jump(I, _).   branch(I) :- jumpi(I, _, _).   branch(I) :- ret(I).
    flow(I, J) :- jump(I, J).
    flow(I, J) :- jumpi(I, J, _).
    flow(I, J) :- jumpi(I, _, J).
    flow(I, J) :- insn(I), !branch(I), J = I + 1, insn(J).
    head(0).
    head(J) :- branch(I), flow(I, J).
    head(J) :- branch(I), J = I + 1, insn(J).
    block(H, H) :- head(H).
    block(H, J) :- block(H, I), !branch(I), flow(I, J), !head(J).
    block_edge(A, B) :- block(A, I), branch(I), flow(I, B).

    % liveness, backwards over the flow
    live_in(I, V) :- var_use(I, V).
    live_in(I, V) :- live_out(I, V), !var_def(I, V).
    live_out(I, V) :- flow(I, J), live_in(J, V).

    % one interval per variable, once liveness has settled
    var(V) :- var_def(_, V).
    interval(V, S, E) :- var(V), S = min I : { live_out(I, V) }, E = max I : { live_in(I, V) }.

    % two registers, each starting with a placeholder that is always the first to go
    reg(0). reg(1). next_reg(0, 1). last_reg(1).
    empty(0, none0). empty(1, none1).
    span(V, S, E) :- interval(V, S, E).
    span(N, -1, 1000) :- empty(_, N).
    evict(A, B, A) :- span(A, _, EA), span(B, _, EB), EA > EB.
    evict(A, B, B) :- span(A, _, EA), span(B, _, EB), EA < EB.
    evict(A, B, A) :- span(A, SA, E), span(B, SB, E), SA > SB.
    evict(A, B, B) :- span(A, SA, E), span(B, SB, E), SA < SB.
    evict(A, B, A) :- span(A, S, E), span(B, S, E), A <= B.
    evict(A, B, B) :- span(A, S, E), span(B, S, E), A > B.

    % the scan: before(I, R, V) holds R's contents as instruction I starts
    after(-1, R, N) :- empty(R, N).
    before(I, R, V) :- insn(I), P = I - 1, after(P, R, V), span(V, _, E), E >= I.
    before(I, R, N) :- insn(I), P = I - 1, after(P, R, V), interval(V, _, E), E < I, empty(R, N).
    defines(I, D) :- var_def(I, D), interval(D, _, _).
    has_def(I) :- defines(I, _).
    % forall registers: fold the best victim along the register order
    victim_upto(I, 0, W) :- defines(I, D), before(I, 0, V), evict(D, V, W).
    victim_upto(I, R, W) :- victim_upto(I, P, B), next_reg(P, R), before(I, R, V), evict(B, V, W).
    victim(I, W) :- victim_upto(I, R, W), last_reg(R).
    after(I, R, V) :- before(I, R, V), !has_def(I).
    after(I, R, V) :- before(I, R, V), victim(I, W), V != W.
    after(I, R, D) :- before(I, R, W), victim(I, W), defines(I, D).

    % a register belongs to a variable only if it holds it for the whole interval
    held(V, R, I) :- after(I, R, V), interval(V, _, _).
    lost(V, R) :- held(V, R, _), interval(V, S, E), insn(I), I >= S, I <= E, !held(V, R, I).
    reg_of(V, R) :- held(V, R, _), !lost(V, R).
    allocated(V) :- reg_of(V, _).
    spilled(V) :- interval(V, _, _), !allocated(V).
""",
)

// drawing: instructions across, one row per variable
val vars = d.query("interval(V, S, E)").column("V").map { it.toString() }.sorted()
fun span(v: String): Pair<Int, Int> {
    val row = d.query("interval($v, S, E)").rows.single()
    return (row[0] as Long).toInt() to (row[1] as Long).toInt()
}
fun x(i: Int) = 80.0 + 36.0 * i
fun y(k: Int) = 50.0 + 34.0 * k
val muted = vec(0.72, 0.78, 0.86, 1.0)
fun box(x0: Double, y0: Double, x1: Double, y1: Double, c: Vec4) = fline {
    moveTo(x0, y0)
    lineTo(x1, y0)
    lineTo(x1, y1)
    lineTo(x0, y1)
    close()
    filled = true
    stroked = false
    color = c
}
fun outline(x0: Double, y0: Double, x1: Double, y1: Double, c: Vec4) = fline {
    moveTo(x0, y0)
    lineTo(x1, y0)
    lineTo(x1, y1)
    lineTo(x0, y1)
    close()
    color = c
    thickness = 1.5
}
fun label(s: String, px: Double, py: Double, size: Double, c: Vec4): List<FLine> {
    val layout = layoutText(s, typeface("Monospaced", size))
    return layout.toFLines(color = c, thickness = 0.0, filled = true, stroked = false).map { line ->
        line.transform { q -> vec(q.x + px, q.y + py, q.z) }
    }
}
fun axes(): List<FLine> =
    vars.indices.flatMap { label(vars[it], 20.0, y(it) + 5.0, 14.0, muted) } +
        (0..16).flatMap { label("$it", x(it) - 7.0, y(vars.size - 1) + 34.0, 12.0, muted) }
val heads = d.query("head(H)").column("H").map { (it as Long).toInt() }.sorted()
val blockOf = d.query("block(H, I)").rows.associate { (it[1] as Long).toInt() to (it[0] as Long).toInt() }
val out = mutableListOf<FLine>()
// one shaded band per basic block, named at the top
heads.forEachIndexed { k, h ->
    val last = blockOf.filter { it.value == h }.keys.max()
    out +=
        box(
            x(h) - 16.0,
            26.0,
            x(last) + 16.0,
            y(vars.size - 1) + 14.0,
            vec(0.5, 0.6, 0.8, if (k % 2 == 0) 0.10 else 0.18),
        )
    out += label("B${k + 1}", (x(h) + x(last)) / 2 - 8.0, 20.0, 15.0, muted)
}
// the loop's back edge, 12 -> 3, as an arc over the top
out += fline {
    moveTo(x(12), 0.0)
    cubicTo(x0 = x(12), y0 = -30.0, x1 = x(3), y1 = -30.0, x = x(3), y = 0.0)
    color = vec(0.98, 0.55, 0.35, 0.9)
    thickness = 1.5
}
out += label("12 to 3", (x(3) + x(12)) / 2 - 24.0, -26.0, 13.0, vec(0.98, 0.55, 0.35, 1.0))
// each interval as a bar, with a dot where the variable is live on entry
vars.forEachIndexed { k, v ->
    val (s, e) = span(v)
    out += box(x(s) - 4.0, y(k) - 7.0, x(e) + 4.0, y(k) + 7.0, vec(0.98, 0.86, 0.30, 0.85))
    d.query("live_in(I, $v)").column("I").forEach {
        out +=
            box(x((it as Long).toInt()) - 2.5, y(k) - 2.5, x(it.toInt()) + 2.5, y(k) + 2.5, vec(0.15, 0.15, 0.2, 1.0))
    }
}
out += axes()
println("${heads.size} blocks, ${vars.size} intervals")
lines(out, w = 720.0, h = 340.0, fitToSize = true)
```

Three rules describe liveness. A variable is live on entry to an instruction if the instruction uses
it, or if it is live on exit from that instruction and the instruction does not redefine it. It is
live on exit if it is live on entry to any successor.
Those are mutually recursive, and the engine runs them until nothing changes. Then `min` and `max`
read off the interval, which is only allowed because liveness is finished by the time the
aggregate looks at it. The dots are `live_in`. `r10` is live all the way round the loop, because
instruction 14, after the loop, still reads it. `r12` is not live from 9 to 12, but its interval
covers them anyway: an interval is one span per variable, and the holes are what linear scan gives
up for its speed.

### The answer arrives a round at a time

Watch the fixpoint develop round by round. Each round adds the facts that follow from the last, so
liveness walks backwards from each use one instruction per round, and round the loop again for the
variables that cross it. The engine records the round each fact first appeared in, and colouring
`live_in` by it shows the walk:

<!--
FIELD_TEST
id: docs.datalog.lsra_rounds
runner: backdoor-box
tags: [docs, datalog, fline]
timeoutSec: 120
waitSec: 2.0
expect:
  outputContains:
    - "liveness settled by round"
-->
```diff_runner {data-lang=kotlin screenshot="assets/datalog/lsra_rounds.png" alt="the same grid of variables against instructions, with a cell wherever a variable is live on entry, coloured by the fixpoint round it appeared in: white at the uses, yellow just above them, fading through grey to deep blue. The bluest cells are r10 at instructions 7 to 10, inside the loop body" wait="2" capture="box" open-outputs="true" embed=true name="datalog-lsra-rounds" w="760" h="360" variant=true}
:::after
val d = Datalog()
d.add(
    """
    #datalog
    % the Wimmer 2010 example: uses and defs per instruction, then control flow
    var_def(0, r10). var_def(1, r11). var_def(3, r12). var_def(4, r13).
    var_def(9, r14). var_def(11, r15). var_def(15, r16).
    var_use(2, r11). var_use(5, r13). var_use(8, r12). var_use(8, r13). var_use(10, r13).
    var_use(12, r14). var_use(12, r15). var_use(14, r10). var_use(14, r12). var_use(16, r16).
    jump(2, 3). jumpi(6, 7, 13). jump(12, 3). ret(16).
    last_insn(16).

    % instructions, the flow between them, and basic blocks
    insn(0).
    insn(N) :- insn(M), last_insn(L), M < L, N = M + 1.
    branch(I) :- jump(I, _).   branch(I) :- jumpi(I, _, _).   branch(I) :- ret(I).
    flow(I, J) :- jump(I, J).
    flow(I, J) :- jumpi(I, J, _).
    flow(I, J) :- jumpi(I, _, J).
    flow(I, J) :- insn(I), !branch(I), J = I + 1, insn(J).
    head(0).
    head(J) :- branch(I), flow(I, J).
    head(J) :- branch(I), J = I + 1, insn(J).
    block(H, H) :- head(H).
    block(H, J) :- block(H, I), !branch(I), flow(I, J), !head(J).
    block_edge(A, B) :- block(A, I), branch(I), flow(I, B).

    % liveness, backwards over the flow
    live_in(I, V) :- var_use(I, V).
    live_in(I, V) :- live_out(I, V), !var_def(I, V).
    live_out(I, V) :- flow(I, J), live_in(J, V).

    % one interval per variable, once liveness has settled
    var(V) :- var_def(_, V).
    interval(V, S, E) :- var(V), S = min I : { live_out(I, V) }, E = max I : { live_in(I, V) }.

    % two registers, each starting with a placeholder that is always the first to go
    reg(0). reg(1). next_reg(0, 1). last_reg(1).
    empty(0, none0). empty(1, none1).
    span(V, S, E) :- interval(V, S, E).
    span(N, -1, 1000) :- empty(_, N).
    evict(A, B, A) :- span(A, _, EA), span(B, _, EB), EA > EB.
    evict(A, B, B) :- span(A, _, EA), span(B, _, EB), EA < EB.
    evict(A, B, A) :- span(A, SA, E), span(B, SB, E), SA > SB.
    evict(A, B, B) :- span(A, SA, E), span(B, SB, E), SA < SB.
    evict(A, B, A) :- span(A, S, E), span(B, S, E), A <= B.
    evict(A, B, B) :- span(A, S, E), span(B, S, E), A > B.

    % the scan: before(I, R, V) holds R's contents as instruction I starts
    after(-1, R, N) :- empty(R, N).
    before(I, R, V) :- insn(I), P = I - 1, after(P, R, V), span(V, _, E), E >= I.
    before(I, R, N) :- insn(I), P = I - 1, after(P, R, V), interval(V, _, E), E < I, empty(R, N).
    defines(I, D) :- var_def(I, D), interval(D, _, _).
    has_def(I) :- defines(I, _).
    % forall registers: fold the best victim along the register order
    victim_upto(I, 0, W) :- defines(I, D), before(I, 0, V), evict(D, V, W).
    victim_upto(I, R, W) :- victim_upto(I, P, B), next_reg(P, R), before(I, R, V), evict(B, V, W).
    victim(I, W) :- victim_upto(I, R, W), last_reg(R).
    after(I, R, V) :- before(I, R, V), !has_def(I).
    after(I, R, V) :- before(I, R, V), victim(I, W), V != W.
    after(I, R, D) :- before(I, R, W), victim(I, W), defines(I, D).

    % a register belongs to a variable only if it holds it for the whole interval
    held(V, R, I) :- after(I, R, V), interval(V, _, _).
    lost(V, R) :- held(V, R, _), interval(V, S, E), insn(I), I >= S, I <= E, !held(V, R, I).
    reg_of(V, R) :- held(V, R, _), !lost(V, R).
    allocated(V) :- reg_of(V, _).
    spilled(V) :- interval(V, _, _), !allocated(V).
""",
)

// drawing: instructions across, one row per variable
val vars = d.query("interval(V, S, E)").column("V").map { it.toString() }.sorted()
fun span(v: String): Pair<Int, Int> {
    val row = d.query("interval($v, S, E)").rows.single()
    return (row[0] as Long).toInt() to (row[1] as Long).toInt()
}
fun x(i: Int) = 80.0 + 36.0 * i
fun y(k: Int) = 50.0 + 34.0 * k
val muted = vec(0.72, 0.78, 0.86, 1.0)
fun box(x0: Double, y0: Double, x1: Double, y1: Double, c: Vec4) = fline {
    moveTo(x0, y0)
    lineTo(x1, y0)
    lineTo(x1, y1)
    lineTo(x0, y1)
    close()
    filled = true
    stroked = false
    color = c
}
fun outline(x0: Double, y0: Double, x1: Double, y1: Double, c: Vec4) = fline {
    moveTo(x0, y0)
    lineTo(x1, y0)
    lineTo(x1, y1)
    lineTo(x0, y1)
    close()
    color = c
    thickness = 1.5
}
fun label(s: String, px: Double, py: Double, size: Double, c: Vec4): List<FLine> {
    val layout = layoutText(s, typeface("Monospaced", size))
    return layout.toFLines(color = c, thickness = 0.0, filled = true, stroked = false).map { line ->
        line.transform { q -> vec(q.x + px, q.y + py, q.z) }
    }
}
fun axes(): List<FLine> =
    vars.indices.flatMap { label(vars[it], 20.0, y(it) + 5.0, 14.0, muted) } +
        (0..16).flatMap { label("$it", x(it) - 7.0, y(vars.size - 1) + 34.0, 12.0, muted) }
val liveIn = d.solve()["live_in"]!!
val uses = d.query("var_use(I, V)").rows.toSet()
val rounds = liveIn.rows().filter { it !in uses }.map { liveIn.roundOf(it) }
val first = rounds.min()
val last = rounds.max()
val out = mutableListOf<FLine>()
for (row in liveIn.rows()) {
    val i = (row[0] as Long).toInt()
    val k = vars.indexOf(row[1].toString())
    // a use is white; the rest go from yellow, the first rounds, to deep blue, the last
    val t = if (row in uses) -1.0 else (liveIn.roundOf(row) - first).toDouble() / (last - first)
    val c = if (t < 0) vec(1.0, 1.0, 1.0, 1.0) else vec(0.98 - 0.8 * t, 0.86 - 0.5 * t, 0.30 + 0.6 * t, 1.0)
    out += box(x(i) - 15.0, y(k) - 10.0, x(i) + 15.0, y(k) + 10.0, c)
}
out += axes()
println("liveness settled by round $last; a use is a white cell, blue cells arrived last")
lines(out, w = 720.0, h = 300.0, fitToSize = true)
```

White cells are the uses. Yellow ones arrived in the first rounds, a step or two above a use; the
deep blue ones, `r10` at the start of the loop body, came last, after liveness had walked back from
14 to the loop test at 6, up to the loop head at 3, and round the back edge from 12. Nothing in the program says "iterate until stable" or "visit blocks in reverse
post-order". That is Datalog at its best.

### Linear scan, one instruction at a time

Now try doing linear scan in Datalog. The algorithm walks the instructions in order with a set of
registers. At each instruction, a register whose interval has ended is freed. At each definition
the new interval needs a register: take a free one, and if there is none, spill whichever interval,
the new one included, ends last.

The program writes the walk as a relation indexed by instruction. `before(I, R, V)` is what
register `R` holds as instruction `I` starts, `after(I, R, V)` what it holds when it ends, and the
rules carry one into the next. An empty register holds a placeholder (`none0`, `none1`) whose span
makes it the first thing evicted, so "take a free one" and "spill the one ending last" are the same
choice, as they are in the post. `evict(A, B, W)` says which of two candidates goes; ends are
compared first, and a later start breaks a tie.

The choice needs "the worst over all registers". That is an aggregate, `max`, and Field's engine
refuses it here: `before` depends on `after`, which depends on the choice, so the aggregate would
sit inside a recursive cycle. The engine names the cycle and stops rather than guess at an order.
The post meets the same wall in Soufflé and uses what it calls its most advanced pattern: walk the
registers in a fixed order and carry the best candidate so far. `victim_upto(I, R, W)` is the
winner among the new variable and registers 0 to `R`; at the last register it is the winner over
all of them. A `forall` becomes a fold, and it only works because registers have an order to walk.

The last step needs a real `forall` too: a variable keeps its register only if the register holds
it at every instruction of its interval. That one is outside the recursion, so stratified negation
can say it directly: the variable `lost` the register if some instruction in its interval finds it
elsewhere.

<!--
FIELD_TEST
id: docs.datalog.lsra_allocation
runner: backdoor-box
tags: [docs, datalog, fline]
timeoutSec: 120
waitSec: 2.0
expect:
  outputContains:
    - "spilled: r10, r12"
-->
```diff_runner {data-lang=kotlin screenshot="assets/datalog/lsra_allocation.png" alt="the intervals again, now coloured by register: r11, r13 and r15 blue for register 1, r14 and r16 yellow for register 0, each labelled reg 0 or reg 1 at its right end. r10 and r12 are hollow red outlines labelled spill, with a thick red tick on r12 at instruction 4 and on r10 at instruction 9, where each lost its register" wait="2" capture="box" open-outputs="true" embed=true name="datalog-lsra-allocation" w="760" h="380"}
:::before
val d = Datalog()
d.add(
    """
    #datalog
    % the Wimmer 2010 example: uses and defs per instruction, then control flow
    var_def(0, r10). var_def(1, r11). var_def(3, r12). var_def(4, r13).
    var_def(9, r14). var_def(11, r15). var_def(15, r16).
    var_use(2, r11). var_use(5, r13). var_use(8, r12). var_use(8, r13). var_use(10, r13).
    var_use(12, r14). var_use(12, r15). var_use(14, r10). var_use(14, r12). var_use(16, r16).
    jump(2, 3). jumpi(6, 7, 13). jump(12, 3). ret(16).
    last_insn(16).

    % instructions, the flow between them, and basic blocks
    insn(0).
    insn(N) :- insn(M), last_insn(L), M < L, N = M + 1.
    branch(I) :- jump(I, _).   branch(I) :- jumpi(I, _, _).   branch(I) :- ret(I).
    flow(I, J) :- jump(I, J).
    flow(I, J) :- jumpi(I, J, _).
    flow(I, J) :- jumpi(I, _, J).
    flow(I, J) :- insn(I), !branch(I), J = I + 1, insn(J).
    head(0).
    head(J) :- branch(I), flow(I, J).
    head(J) :- branch(I), J = I + 1, insn(J).
    block(H, H) :- head(H).
    block(H, J) :- block(H, I), !branch(I), flow(I, J), !head(J).
    block_edge(A, B) :- block(A, I), branch(I), flow(I, B).

    % liveness, backwards over the flow
    live_in(I, V) :- var_use(I, V).
    live_in(I, V) :- live_out(I, V), !var_def(I, V).
    live_out(I, V) :- flow(I, J), live_in(J, V).

    % one interval per variable, once liveness has settled
    var(V) :- var_def(_, V).
    interval(V, S, E) :- var(V), S = min I : { live_out(I, V) }, E = max I : { live_in(I, V) }.

""",
)

:::fold Drawing the interval chart
// drawing: instructions across, one row per variable
val vars = d.query("interval(V, S, E)").column("V").map { it.toString() }.sorted()
fun span(v: String): Pair<Int, Int> {
    val row = d.query("interval($v, S, E)").rows.single()
    return (row[0] as Long).toInt() to (row[1] as Long).toInt()
}
fun x(i: Int) = 80.0 + 36.0 * i
fun y(k: Int) = 50.0 + 34.0 * k
val muted = vec(0.72, 0.78, 0.86, 1.0)
fun box(x0: Double, y0: Double, x1: Double, y1: Double, c: Vec4) = fline {
    moveTo(x0, y0)
    lineTo(x1, y0)
    lineTo(x1, y1)
    lineTo(x0, y1)
    close()
    filled = true
    stroked = false
    color = c
}
fun outline(x0: Double, y0: Double, x1: Double, y1: Double, c: Vec4) = fline {
    moveTo(x0, y0)
    lineTo(x1, y0)
    lineTo(x1, y1)
    lineTo(x0, y1)
    close()
    color = c
    thickness = 1.5
}
fun label(s: String, px: Double, py: Double, size: Double, c: Vec4): List<FLine> {
    val layout = layoutText(s, typeface("Monospaced", size))
    return layout.toFLines(color = c, thickness = 0.0, filled = true, stroked = false).map { line ->
        line.transform { q -> vec(q.x + px, q.y + py, q.z) }
    }
}
fun axes(): List<FLine> =
    vars.indices.flatMap { label(vars[it], 20.0, y(it) + 5.0, 14.0, muted) } +
        (0..16).flatMap { label("$it", x(it) - 7.0, y(vars.size - 1) + 34.0, 12.0, muted) }
val heads = d.query("head(H)").column("H").map { (it as Long).toInt() }.sorted()
val blockOf = d.query("block(H, I)").rows.associate { (it[1] as Long).toInt() to (it[0] as Long).toInt() }
val out = mutableListOf<FLine>()
// one shaded band per basic block, named at the top
heads.forEachIndexed { k, h ->
    val last = blockOf.filter { it.value == h }.keys.max()
    out +=
        box(
            x(h) - 16.0,
            26.0,
            x(last) + 16.0,
            y(vars.size - 1) + 14.0,
            vec(0.5, 0.6, 0.8, if (k % 2 == 0) 0.10 else 0.18),
        )
    out += label("B${k + 1}", (x(h) + x(last)) / 2 - 8.0, 20.0, 15.0, muted)
}
// the loop's back edge, 12 -> 3, as an arc over the top
out += fline {
    moveTo(x(12), 0.0)
    cubicTo(x0 = x(12), y0 = -30.0, x1 = x(3), y1 = -30.0, x = x(3), y = 0.0)
    color = vec(0.98, 0.55, 0.35, 0.9)
    thickness = 1.5
}
out += label("12 to 3", (x(3) + x(12)) / 2 - 24.0, -26.0, 13.0, vec(0.98, 0.55, 0.35, 1.0))
// each interval as a bar, with a dot where the variable is live on entry
vars.forEachIndexed { k, v ->
    val (s, e) = span(v)
    out += box(x(s) - 4.0, y(k) - 7.0, x(e) + 4.0, y(k) + 7.0, vec(0.98, 0.86, 0.30, 0.85))
    d.query("live_in(I, $v)").column("I").forEach {
        out +=
            box(x((it as Long).toInt()) - 2.5, y(k) - 2.5, x(it.toInt()) + 2.5, y(k) + 2.5, vec(0.15, 0.15, 0.2, 1.0))
    }
}
out += axes()
println("${heads.size} blocks, ${vars.size} intervals")
lines(out, w = 720.0, h = 340.0, fitToSize = true)
:::endfold
:::after
val d = Datalog()
d.add(
    """
    #datalog
    % the Wimmer 2010 example: uses and defs per instruction, then control flow
    var_def(0, r10). var_def(1, r11). var_def(3, r12). var_def(4, r13).
    var_def(9, r14). var_def(11, r15). var_def(15, r16).
    var_use(2, r11). var_use(5, r13). var_use(8, r12). var_use(8, r13). var_use(10, r13).
    var_use(12, r14). var_use(12, r15). var_use(14, r10). var_use(14, r12). var_use(16, r16).
    jump(2, 3). jumpi(6, 7, 13). jump(12, 3). ret(16).
    last_insn(16).

    % instructions, the flow between them, and basic blocks
    insn(0).
    insn(N) :- insn(M), last_insn(L), M < L, N = M + 1.
    branch(I) :- jump(I, _).   branch(I) :- jumpi(I, _, _).   branch(I) :- ret(I).
    flow(I, J) :- jump(I, J).
    flow(I, J) :- jumpi(I, J, _).
    flow(I, J) :- jumpi(I, _, J).
    flow(I, J) :- insn(I), !branch(I), J = I + 1, insn(J).
    head(0).
    head(J) :- branch(I), flow(I, J).
    head(J) :- branch(I), J = I + 1, insn(J).
    block(H, H) :- head(H).
    block(H, J) :- block(H, I), !branch(I), flow(I, J), !head(J).
    block_edge(A, B) :- block(A, I), branch(I), flow(I, B).

    % liveness, backwards over the flow
    live_in(I, V) :- var_use(I, V).
    live_in(I, V) :- live_out(I, V), !var_def(I, V).
    live_out(I, V) :- flow(I, J), live_in(J, V).

    % one interval per variable, once liveness has settled
    var(V) :- var_def(_, V).
    interval(V, S, E) :- var(V), S = min I : { live_out(I, V) }, E = max I : { live_in(I, V) }.

    % two registers, each starting with a placeholder that is always the first to go
    reg(0). reg(1). next_reg(0, 1). last_reg(1).
    empty(0, none0). empty(1, none1).
    span(V, S, E) :- interval(V, S, E).
    span(N, -1, 1000) :- empty(_, N).
    evict(A, B, A) :- span(A, _, EA), span(B, _, EB), EA > EB.
    evict(A, B, B) :- span(A, _, EA), span(B, _, EB), EA < EB.
    evict(A, B, A) :- span(A, SA, E), span(B, SB, E), SA > SB.
    evict(A, B, B) :- span(A, SA, E), span(B, SB, E), SA < SB.
    evict(A, B, A) :- span(A, S, E), span(B, S, E), A <= B.
    evict(A, B, B) :- span(A, S, E), span(B, S, E), A > B.

    % the scan: before(I, R, V) holds R's contents as instruction I starts
    after(-1, R, N) :- empty(R, N).
    before(I, R, V) :- insn(I), P = I - 1, after(P, R, V), span(V, _, E), E >= I.
    before(I, R, N) :- insn(I), P = I - 1, after(P, R, V), interval(V, _, E), E < I, empty(R, N).
    defines(I, D) :- var_def(I, D), interval(D, _, _).
    has_def(I) :- defines(I, _).
    % forall registers: fold the best victim along the register order
    victim_upto(I, 0, W) :- defines(I, D), before(I, 0, V), evict(D, V, W).
    victim_upto(I, R, W) :- victim_upto(I, P, B), next_reg(P, R), before(I, R, V), evict(B, V, W).
    victim(I, W) :- victim_upto(I, R, W), last_reg(R).
    after(I, R, V) :- before(I, R, V), !has_def(I).
    after(I, R, V) :- before(I, R, V), victim(I, W), V != W.
    after(I, R, D) :- before(I, R, W), victim(I, W), defines(I, D).

    % a register belongs to a variable only if it holds it for the whole interval
    held(V, R, I) :- after(I, R, V), interval(V, _, _).
    lost(V, R) :- held(V, R, _), interval(V, S, E), insn(I), I >= S, I <= E, !held(V, R, I).
    reg_of(V, R) :- held(V, R, _), !lost(V, R).
    allocated(V) :- reg_of(V, _).
    spilled(V) :- interval(V, _, _), !allocated(V).
""",
)

:::fold Drawing the register allocation chart
// drawing: instructions across, one row per variable
val vars = d.query("interval(V, S, E)").column("V").map { it.toString() }.sorted()
fun span(v: String): Pair<Int, Int> {
    val row = d.query("interval($v, S, E)").rows.single()
    return (row[0] as Long).toInt() to (row[1] as Long).toInt()
}
fun x(i: Int) = 80.0 + 36.0 * i
fun y(k: Int) = 50.0 + 34.0 * k
val muted = vec(0.72, 0.78, 0.86, 1.0)
fun box(x0: Double, y0: Double, x1: Double, y1: Double, c: Vec4) = fline {
    moveTo(x0, y0)
    lineTo(x1, y0)
    lineTo(x1, y1)
    lineTo(x0, y1)
    close()
    filled = true
    stroked = false
    color = c
}
fun outline(x0: Double, y0: Double, x1: Double, y1: Double, c: Vec4) = fline {
    moveTo(x0, y0)
    lineTo(x1, y0)
    lineTo(x1, y1)
    lineTo(x0, y1)
    close()
    color = c
    thickness = 1.5
}
fun label(s: String, px: Double, py: Double, size: Double, c: Vec4): List<FLine> {
    val layout = layoutText(s, typeface("Monospaced", size))
    return layout.toFLines(color = c, thickness = 0.0, filled = true, stroked = false).map { line ->
        line.transform { q -> vec(q.x + px, q.y + py, q.z) }
    }
}
fun axes(): List<FLine> =
    vars.indices.flatMap { label(vars[it], 20.0, y(it) + 5.0, 14.0, muted) } +
        (0..16).flatMap { label("$it", x(it) - 7.0, y(vars.size - 1) + 34.0, 12.0, muted) }
val regColour = [vec(0.98, 0.86, 0.30, 0.9), vec(0.45, 0.70, 0.98, 0.9)]
val regOf = d.query("reg_of(V, R)").rows.associate { it[0].toString() to (it[1] as Long).toInt() }
val out = mutableListOf<FLine>()
vars.forEachIndexed { k, v ->
    val (s, e) = span(v)
    val r = regOf[v]
    out +=
        if (r != null) {
            box(x(s) - 4.0, y(k) - 7.0, x(e) + 4.0, y(k) + 7.0, regColour[r])
        } else {
            outline(x(s) - 4.0, y(k) - 7.0, x(e) + 4.0, y(k) + 7.0, vec(0.9, 0.35, 0.35, 1.0))
        }
    out += label(if (r != null) "reg $r" else "spill", x(e) + 12.0, y(k) + 5.0, 13.0, muted)
}
// where each spill was decided: the definition that found both registers taken
d.query("victim(I, W), interval(W, S, E)").rows.forEach {
    val i = (it[0] as Long).toInt()
    val k = vars.indexOf(it[1].toString())
    out += fline {
        moveTo(x(i), y(k) - 12.0)
        lineTo(x(i), y(k) + 12.0)
        color = vec(0.9, 0.35, 0.35, 1.0)
        thickness = 3.0
    }
}
out += axes()
println("spilled: " + d.query("spilled(V)").column("V").map { it.toString() }.sorted().joinToString(", "))
lines(out, w = 720.0, h = 320.0, fitToSize = true)
:::endfold
```

Two registers, seven intervals, two spills. At instruction 4, `r13` is defined while `r10` and `r12`
hold both registers; `r13` ends at 10, `r10` and `r12` both at 14, so
the tie goes to the later start and `r12` is spilled. At 9 the same thing happens to `r10` when `r14` arrives. Everything else fits
around them. The allocation is the one an ordinary imperative linear scan gives on these intervals,
which `DatalogLinearScanTest` checks along with the intervals themselves.

### Why `r12` was spilled

A decision made near round 90 of a fixpoint is a long proof: every scan state before it is a premise
of the next. `why` takes a `depth` that expands that many rule steps and shows the premises below
with the round they arrived in, which is the readable part of the answer:

<!--
FIELD_TEST
id: docs.datalog.lsra_why
runner: backdoor-box
tags: [docs, datalog, tohtml]
timeoutSec: 120
waitSec: 2.0
expect:
  outputContains:
    - "victim(4, r12)"
    - "evict(r10, r12, r12)"
-->
```diff_runner {data-lang=kotlin screenshot="assets/datalog/lsra_why.png" alt="a derivation tree headed why victim(4, r12): victim from victim_upto(4, 1, r12), which comes from victim_upto(4, 0, r10), the fact next_reg(0, 1), before(4, 1, r12) and evict(r10, r12, r12), the last resting on span(r10, 0, 14) and span(r12, 3, 14). Deeper premises such as before(4, 0, r10) and after(3, 1, r12) are shown unexpanded with the round they were derived in" wait="2" wait-output=true wait-output-kind=display wait-output-channel="main" capture="box" embed=true name="datalog-lsra-why" w="900" h="420"}
:::after
val d = Datalog()
d.add(
    """
    #datalog
    % the Wimmer 2010 example: uses and defs per instruction, then control flow
    var_def(0, r10). var_def(1, r11). var_def(3, r12). var_def(4, r13).
    var_def(9, r14). var_def(11, r15). var_def(15, r16).
    var_use(2, r11). var_use(5, r13). var_use(8, r12). var_use(8, r13). var_use(10, r13).
    var_use(12, r14). var_use(12, r15). var_use(14, r10). var_use(14, r12). var_use(16, r16).
    jump(2, 3). jumpi(6, 7, 13). jump(12, 3). ret(16).
    last_insn(16).

    % instructions, the flow between them, and basic blocks
    insn(0).
    insn(N) :- insn(M), last_insn(L), M < L, N = M + 1.
    branch(I) :- jump(I, _).   branch(I) :- jumpi(I, _, _).   branch(I) :- ret(I).
    flow(I, J) :- jump(I, J).
    flow(I, J) :- jumpi(I, J, _).
    flow(I, J) :- jumpi(I, _, J).
    flow(I, J) :- insn(I), !branch(I), J = I + 1, insn(J).
    head(0).
    head(J) :- branch(I), flow(I, J).
    head(J) :- branch(I), J = I + 1, insn(J).
    block(H, H) :- head(H).
    block(H, J) :- block(H, I), !branch(I), flow(I, J), !head(J).
    block_edge(A, B) :- block(A, I), branch(I), flow(I, B).

    % liveness, backwards over the flow
    live_in(I, V) :- var_use(I, V).
    live_in(I, V) :- live_out(I, V), !var_def(I, V).
    live_out(I, V) :- flow(I, J), live_in(J, V).

    % one interval per variable, once liveness has settled
    var(V) :- var_def(_, V).
    interval(V, S, E) :- var(V), S = min I : { live_out(I, V) }, E = max I : { live_in(I, V) }.

    % two registers, each starting with a placeholder that is always the first to go
    reg(0). reg(1). next_reg(0, 1). last_reg(1).
    empty(0, none0). empty(1, none1).
    span(V, S, E) :- interval(V, S, E).
    span(N, -1, 1000) :- empty(_, N).
    evict(A, B, A) :- span(A, _, EA), span(B, _, EB), EA > EB.
    evict(A, B, B) :- span(A, _, EA), span(B, _, EB), EA < EB.
    evict(A, B, A) :- span(A, SA, E), span(B, SB, E), SA > SB.
    evict(A, B, B) :- span(A, SA, E), span(B, SB, E), SA < SB.
    evict(A, B, A) :- span(A, S, E), span(B, S, E), A <= B.
    evict(A, B, B) :- span(A, S, E), span(B, S, E), A > B.

    % the scan: before(I, R, V) holds R's contents as instruction I starts
    after(-1, R, N) :- empty(R, N).
    before(I, R, V) :- insn(I), P = I - 1, after(P, R, V), span(V, _, E), E >= I.
    before(I, R, N) :- insn(I), P = I - 1, after(P, R, V), interval(V, _, E), E < I, empty(R, N).
    defines(I, D) :- var_def(I, D), interval(D, _, _).
    has_def(I) :- defines(I, _).
    % forall registers: fold the best victim along the register order
    victim_upto(I, 0, W) :- defines(I, D), before(I, 0, V), evict(D, V, W).
    victim_upto(I, R, W) :- victim_upto(I, P, B), next_reg(P, R), before(I, R, V), evict(B, V, W).
    victim(I, W) :- victim_upto(I, R, W), last_reg(R).
    after(I, R, V) :- before(I, R, V), !has_def(I).
    after(I, R, V) :- before(I, R, V), victim(I, W), V != W.
    after(I, R, D) :- before(I, R, W), victim(I, W), defines(I, D).

    % a register belongs to a variable only if it holds it for the whole interval
    held(V, R, I) :- after(I, R, V), interval(V, _, _).
    lost(V, R) :- held(V, R, _), interval(V, S, E), insn(I), I >= S, I <= E, !held(V, R, I).
    reg_of(V, R) :- held(V, R, _), !lost(V, R).
    allocated(V) :- reg_of(V, _).
    spilled(V) :- interval(V, _, _), !allocated(V).
""",
)
display("main", d.why("victim(4, r12)", depth = 3))
```

Read it from the top. The victim at instruction 4 is the winner at the last register. That winner
came from folding register 1 into the winner over register 0, which was `r10` against the new
`r13`. Register 1 held `r12` as instruction 4 started, and `evict(r10, r12, r12)` decided between
the two: the same end, and `r12` started later. The fold is the `forall`, and the proof shows it
working one register at a time.

Liveness and intervals take just a few rules in Datalog. The scan takes more code. We wrote
a loop as a sequence of relations over time, with a fold for `forall` and placeholders for empty
registers. That gives us a proof of each decision at the cost of keeping a set of facts for all
seventeen states. The post lists the obvious next steps, skipping instructions where nothing happens and comparing candidates
on demand.

## Reference

**Syntax.** `%` and `//` start a line comment, `/* */` a block. A clause ends with `.`. A variable
starts with a capital letter or `_`; everything else lowercase is a constant string. Numbers,
`"strings"`, `true`, `false` and `null` are literals. `!goal` or `not goal` negates. `?- goal.`
records a query.

**Arithmetic.** `+ - * /`, `mod`, `div`, and comparisons `= != < <= > >=`. `X = expr` binds `X`
when nothing has bound it yet and compares when something has. `+` concatenates if either side is a
string. Every integral number is stored as a `Long`, including a computed `4.0 / 2.0`, so
arithmetic results join with stated facts.

**Functions.** `abs sign sqrt floor ceil round pow exp log sin cos tan atan2 hypot min max len
upper lower trim cat substr indexOf contains startsWith endsWith split num str int not`. A call to
one of these on its own is a test, so `contains(N, "shader")` filters.

**Aggregates.** `count sum min max mean collect`, written `X = op Expr : { body }` (`count` takes
no expression). `min`, `max` and `mean` of an empty group have no value, so the rule does not fire
for that group; `count` and `sum` give 0. The target has to be a variable nothing has bound yet, so
"the maximum, and who earned it" is two rules rather than one.

**Explaining.** `why(goal)` returns a derivation tree, through aggregates and negation as well as
rules, or null when the fact is not in the model. `why(goal, depth = n)` expands n rule steps and
shows deeper premises with the round they were derived in. `whyNot(goal)` returns the narrowing walk instead.
Both implement `ToHTML`, so `display(…)` of either from a Kotlin box draws an indented table; the
`#why` and `#whynot` directives inside a Datalog box print `render()`'s plain text instead.

**What it refuses.** A rule whose head has a variable the body never binds. A negated goal whose
variables are bound nowhere else. A predicate used at two different arities. Negation or
aggregation inside a recursive cycle, which it reports with the cycle named rather than picking an
evaluation order.

**Source.** `src/jvmMain/kotlin/afield/data/query/datalog/`.

## See also

For constraints on neighbouring tiles, see [Wave Function Collapse](wfc_examples.md).

See [A Generator, Graded by Datalog](chain_flow_islands.md) for scoring connected regions.

## API reference

- Facts and explanations: [`Datalog`](reference/languages.md#datalog-kt-datalog), [`Datalog.add`](reference/languages.md#datalog-kt--datalog--add), [`Datalog.why`](reference/languages.md#datalog-kt--datalog--why).
