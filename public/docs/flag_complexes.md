# Flag complexes and graph reductions

Any graph can be read as a shape. Fill in every triangle of mutually connected vertices, every
tetrahedron of four mutually connected vertices, and so on: the result is the graph's **clique
complex** (or flag complex). A square of four vertices is a loop with a hole in it; add a
diagonal and the two triangles fill it in. Clique complexes turn up wherever a network is asked
about its shape: neighbourhood graphs of point clouds, sensor coverage, cop-and-robber games.

`afield.geometry.topology.flag` answers two questions about them. `homology(p)` counts the
holes in each dimension (the Betti numbers, over the field with `p` elements). `reducesToPoint()`
asks whether the graph can be taken apart one piece at a time without ever changing its shape:
delete a vertex when its **link** (the graph on its neighbours) itself takes apart down to a
point, or delete an edge when the graph on the common neighbours of its two ends does. These are
Ivashchenko's reductions. Every deletion keeps the shape, so a graph that reduces to a point is
contractible.

This example builds a wheel with a fan of triangles hanging off it and reduces it step by step.
Each panel is the graph before one deletion, captioned with what is deleted: the vertex or edge
about to go is orange, and its link, the part that had to reduce to a point first, is blue.

```diffstatic_runner {data-lang=kotlin screenshot="assets/flag_complexes/steps.png" alt="a grid of small panels on black, each a graph of white dots and grey lines. In the first, a wheel of six rim vertices around a hub with two more vertices hanging off the rim; one vertex is orange and its neighbours and the lines among them are blue. Each later panel has one vertex or edge fewer, down to a single dot in the last panel" wait="5" timeout="240" capture="box" open-outputs="true" padding="20" name="flag-steps" embed=true}
import afield.geometry.topology.flag.*

// A wheel: hub 6 joined to a rim of six; then 7 joined to rim vertices 0 and 1, and 8 to 1 and 7.
val rim = (0 until 6).map { it to (it + 1) % 6 } + (0 until 6).map { it to 6 }
val graph = FlagGraph.of(9, rim + listOf(0 to 7, 1 to 7, 1 to 8, 7 to 8))
val trace = FlagReducer.reduce(graph)

val wheel = circleLayout(FlagGraph.cycle(6), 100.0, 100.0, 60.0)
val positions =
    wheel + mapOf(6 to doubleArrayOf(100.0, 100.0), 7 to doubleArrayOf(170.0, 25.0), 8 to doubleArrayOf(185.0, 85.0))
val black = Img(200, 200, 3, FloatArray(200 * 200 * 3))
val panels =
    trace.steps.map { s ->
        (if (s.vertex != null) "vertex ${s.vertex}" else "edge ${s.edge!!.first}-${s.edge!!.second}") to
            black.drawFLines(
                s.before.toFLines(
                    positions,
                    highlight = s.link,
                    mark = listOfNotNull(s.vertex) + (s.edge?.toList() ?: emptyList()),
                ),
                scale = 1.5,
            )
    } + ("${trace.end.vertices.size} vertex left" to black.drawFLines(trace.end.toFLines(positions), scale = 1.5))
showImgGrid(*panels.toTypedArray(), columns = 4, cellSide = 300)
```

The first deletions are vertices whose neighbours form a path or a fan, which shrink to a point
easily. The hub goes late: its link is the whole rim, a loop, until enough of the rim has gone
that what is left is a path.

## When nothing can go

A loop of four vertices cannot be reduced at all: each vertex's link is two vertices with no edge
between them, and two separate points do not shrink to one. Its homology says why: one piece
(b0 = 1) and one loop (b1 = 1). The octahedron is stuck for the same kind of reason one dimension
up. Its clique complex is a hollow sphere, every vertex's link is a square, and `homology()`
reports one piece and one enclosed cavity, `[1, 0, 1]`.

```diffstatic_runner {data-lang=kotlin screenshot="assets/flag_complexes/stuck.png" alt="two panels on black. Left, a square of four white dots and grey lines, captioned with Betti numbers 1, 1 and stuck. Right, the octahedron drawn as six dots around a circle with every dot joined to all but its opposite, captioned Betti numbers 1, 0, 1 and stuck" wait="5" timeout="240" capture="box" open-outputs="true" padding="20" name="flag-stuck" embed=true}
import afield.geometry.topology.flag.*

val black = Img(200, 200, 3, FloatArray(200 * 200 * 3))
val panels =
    listOf("square" to FlagGraph.cycle(4), "octahedron" to FlagGraph.octahedron()).map { (name, g) ->
        "$name ${g.homology()} ${if (g.reducesToPoint()) "reduces" else "stuck"}" to
            black.drawFLines(g.toFLines(circleLayout(g, 100.0, 100.0, 70.0)), scale = 1.5)
    }
showImgGrid(*panels.toTypedArray(), columns = 2, cellSide = 300)
```

These two are stuck because they have holes. The interesting question is whether a graph with no
holes at all can still be stuck.

## Contractible but stuck: fourteen vertices

It can, but not with fewer than fourteen vertices. Espinoza, Frías-Armenta, Hernández-Amador and
Hernández-Hernández searched every smaller graph and found the first examples at fourteen; their
Table 1 lists them ([arXiv:2611.37649](https://arxiv.org/abs/2611.37649), CC BY 4.0, from which
`FlagExamples` copies its graphs). `FlagExamples.g14a` has a contractible clique complex, so
`homology` finds nothing over F2 or F3, yet no vertex and no edge can be deleted.

Add the single edge between vertices 0 and 1 (`FlagExamples.g14aPlus`) and the graph reduces all
the way. The right-hand panel shows the new edge in orange and its link in blue: the common
neighbours of 0 and 1 form a path, 8–12–5–10–13, which shrinks to a point.

```diffstatic_runner {data-lang=kotlin screenshot="assets/flag_complexes/g14.png" alt="two panels on black, each fourteen white dots around a circle joined by many grey chords. Left, captioned with Betti numbers 1, 0, 0 over F2 and zero deletions. Right, the same graph with one extra orange chord between the top dot and the next, five dots and the chords among them in blue, captioned 18 steps to a point" wait="5" timeout="240" capture="box" open-outputs="true" padding="20" name="flag-g14" embed=true}
import afield.geometry.topology.flag.*

val g = FlagExamples.g14a
val plus = FlagExamples.g14aPlus
val at = circleLayout(g, 100.0, 100.0, 80.0)
val black = Img(200, 200, 3, FloatArray(200 * 200 * 3))
val trace = FlagReducer.reduce(plus)
showImgGrid(
    "G14a: F2 ${g.homology(2)}, ${FlagReducer.candidates(g).size} deletions" to
        black.drawFLines(g.toFLines(at, pointSize = 7.0), scale = 2.0),
    "+ edge 0-1: ${trace.steps.size} steps to a point" to
        black.drawFLines(
            plus.toFLines(at, highlight = plus.edgeLink(0, 1), mark = [0, 1], pointSize = 7.0),
            scale = 2.0,
        ),
    columns = 2,
    cellSide = 420,
)
```

The order of deletions matters. Taken greedily, the first deletable thing in `g14aPlus` is the new
edge 0–1 itself, which puts the graph straight back to the stuck `g14a`; `FlagReducer.reduceGreedy`
does exactly that. `reduce` searches, backing out of dead ends, and finds an order that works.

## Holes that depend on how you count

Homology over F2 counts holes modulo 2; over F3, modulo 3. A loop that wraps three times around
something and closes up is invisible to one and visible to the other. The paper's thirteen-vertex
graph `FlagExamples.g13` is the smallest of this kind: over F2 it has no holes at all, over F3 it
has one loop and one cavity. Like the fourteen-vertex graph it is stuck, but here for a reason
homology can see, as long as it counts with the right prime.

```diffstatic_runner {data-lang=kotlin screenshot="assets/flag_complexes/g13.png" alt="one panel on black: thirteen white dots around a circle joined by many grey chords, captioned with Betti numbers 1, 0, 0 over F2 and 1, 1, 1 over F3" wait="5" timeout="240" capture="box" open-outputs="true" padding="20" name="flag-g13" embed=true}
import afield.geometry.topology.flag.*

val g = FlagExamples.g13
val black = Img(200, 200, 3, FloatArray(200 * 200 * 3))
showImgGrid(
    "G13: F2 ${g.homology(2)}, F3 ${g.homology(3)}" to
        black.drawFLines(g.toFLines(circleLayout(g, 100.0, 100.0, 80.0), pointSize = 7.0), scale = 2.0),
    columns = 1,
    cellSide = 420,
)
```

## How often random graphs reduce

Small random graphs rarely land in the gap between "no holes" and "reduces". This example draws
300 random graphs at each size from 5 to 9 vertices, each edge present with probability one half,
and counts, per size, how many have no holes over F2 (the blue bar) and how
many reduce to a point (the orange bar). Below fourteen vertices a contractible clique complex always
reduces, so a blue bar taller than its orange one would be a graph that is acyclic over F2 but not
contractible, which the paper says first happens at thirteen.

```diffstatic_runner {data-lang=kotlin screenshot="assets/flag_complexes/random.png" alt="five small panels on black, one per size from 5 to 9 vertices, each with a blue bar and an orange bar of the same height, the bars getting shorter as the size grows; each panel captioned with its size" wait="5" timeout="300" capture="box" open-outputs="true" padding="20" name="flag-random" embed=true}
import afield.geometry.topology.flag.*

val random = java.util.Random(7)
val sizes = 5..9
val counts = sizes.map { n ->
    val graphs = (0 until 300).map { FlagGraph.random(n, 0.5, random) }
    Triple(n, graphs.count { it.isAcyclic(2) }, graphs.count { it.reducesToPoint() })
}
val black = Img(60, 160, 3, FloatArray(60 * 160 * 3))
val panels = counts.map { (n, acyclic, reduces) ->
    val bars = listOf(18.0 to (acyclic to Vec4(0.3f, 0.75f, 1f, 1f)), 42.0 to (reduces to Vec4(1f, 0.45f, 0.2f, 1f))).map {
        (x, bar) ->
        FLine().moveTo(x, 150.0).lineTo(x, 150.0 - bar.first * 0.45).also {
            it.properties["color"] = bar.second
            it.properties["thickness"] = 16.0
        }
    }
    "n=$n" to black.drawFLines(bars, scale = 2.0)
}
showImgGrid(*panels.toTypedArray(), columns = 5, cellSide = 200)
```

## What you get

A `FlagGraph` is built from vertices and edges (`FlagGraph.of(n, edges)`, or
`fromHigherNeighbours` for the paper's table format), and has `neighbours`, `link(v)`,
`edgeLink(a, b)`, `induced`, `minusVertex`, `minusEdge` and `plusEdge`. `cliques()` lists every
simplex by dimension; `homology(p)` gives the Betti numbers over F_p and `isAcyclic(p)` checks for
the homology of a point. `cycle`, `cone`, `octahedron` and `random` build test graphs.

`FlagReducer.reduce(graph)` returns a `ReductionTrace` with each `ReductionStep` (the vertex or
edge deleted, its link, and the graph before and after) and `reachedPoint`;
`FlagReducer.candidates(graph)` lists every deletion possible right now. `circleLayout` and
`toFLines` draw a graph, with a link and a candidate picked out, for `drawFLines` or the canvas.

The homology is computed by Gaussian elimination on dense boundary matrices, which is fine for
graphs of a few dozen vertices; the clique complex of a dense graph grows quickly beyond that.

## Where to go next

- [Mapper graphs](mapper.md) build a graph from a point cloud; its clique complex is one way to
  ask about holes beyond the loops Mapper counts.
- [Morse–Smale complexes](morse_smale.md) and [contour trees](contour_trees.md) find the topology
  of a field on a grid rather than of a graph.
- The paper, [Graph reductions and the topology of flag complexes](https://arxiv.org/abs/2611.37649),
  has the proofs, the full Table 1 (two more fourteen-vertex graphs) and the computer search.
