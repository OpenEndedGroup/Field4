# Rail Cube Layouts

Rail Cube is a toy train track made of cube-sized wooden blocks: straights, left and right curves,
curves that climb a wall or drop over an edge, and one cross. A layout uses every block in the set
and closes into a single circuit, which may climb all over the outside of a cube-shaped stack and
come back through itself at the cross. Build a route in Field, check whether the train can complete
it, and score it. You can also test for knots and watch a box search for layouts with different
sets of blocks.

The model follows Chen's [Rail Cube in Prolog](https://chen.cat/prolog/railcube/), which describes
the pieces, the scoring and a pruned search, and publishes the best layout known for the boxed
set. Field's version is Kotlin, written from that page's description; no code was copied.

Here is that layout, a 47-point trefoil knot in a 9 × 7 × 6 box:

```diffstatic_runner {data-lang=kotlin screenshot="assets/rail_cube/trefoil.png" alt="A 9 by 7 by 6 wireframe box holding translucent cubes coloured by block type: sand straights, blue left curves, green right curves, orange wall-climbing curves, violet edge-dropping curves and a yellow cross. A pale rail winds through them, short cyan ticks along it point to the floor the train rides on, and orange strokes mark where the train passes face to face with other track" wait="6.0" capture="box" open-outputs="true" padding="20" name="rail-cube-trefoil" embed=true}
import afield.geometry.railcube.*

val layout = RailLayout.parse("XOISISLISSISSSOSLSLLOSXSRRIROSISIRIS")
three(name = "rail-trefoil", width = 760, height = 520) {
    railLayout(layout)
    railCamera()
    title(layout.letters)
    caption("${layout.metrics()}")
}
```

`RailLayout.parse` walks the letters from the cross and checks every block; `metrics()` scores the
result and `railLayout` draws it in a [three.js view](three_output.md) you can orbit.

## The pieces

A layout is a string of letters, one per block, read in the direction the train runs:

| Letter | Block | What it does to the train |
| --- | --- | --- |
| `S` | straight | one cube forward |
| `L`, `R` | left, right curve | a quarter turn on the same floor; the curve fills a 2 × 2 square |
| `I` | inside curve | climbs the wall in front: that wall becomes the floor |
| `O` | outside curve | drops over the edge ahead onto the face below |
| `X` | cross | a straight, passed twice; the second pass crosses the first at right angles |

The train's state is its cell, which way is the floor, and which way it is heading: six floors
times four headings, 24 orientations. Each block is a move written in the train's own frame
(forward, left, up), turned into the current orientation before it is applied, which is why one
`I` can climb a wall from any floor. The boxed set has 14 straights, 4 left, 4 right, 8 inside and
4 outside curves and the cross, so a full layout is 36 letters.

A layout is valid when no two blocks share a cube, no block sits where the train needs clearance,
the second pass of the cross arrives at the cross square-on to the first, and the train ends where
it began, facing the same way. `parse` says which block broke which rule:

```diffstatic {data-lang=kotlin}
import afield.geometry.railcube.*

println(RailLayout.parse("XSSSS").failure)
println(RailLayout.parse("XSRRRSXSLLLS"))
```

The second line is the smallest figure eight there is: four straights, three right curves and
three left.

## The score

Can you beat 47 points? Here is how the score is worked out:

- **close calls**: cubes the train passes through that touch, face to face, a block that is not
  its neighbour along the track, one point each;
- **orientations**: one point for each of the 24 orientations the train takes;
- **longest side** of the bounding box, subtracted;
- **repeats**: a block the same as the two before it, one point off;
- **knot**: ten points if the track is knotted.

For the trefoil above that is 32 + 15 − 9 − 1 + 10 = 47. `RailMetrics` carries every term:
`closeCalls`, `orientations`, `longestSide`, `repeats`, `knot`, `size` and `score`.

The knot test projects the rail's centreline (sampled through each block at the toy's
proportions) onto a plane, reads off the crossings, and computes the
[Alexander polynomial](https://en.wikipedia.org/wiki/Alexander_polynomial) exactly with integer
arithmetic. At the cross the two passes meet in space, so it tries the second pass lifted over and
then under; a track is knotted if either is. A polynomial other than 1 proves a knot; a few knots
have polynomial 1 and go undetected, as on the source page. `metrics().alexander` returns the
coefficients, lowest power first:

```diffstatic {data-lang=kotlin}
import afield.geometry.railcube.*

println(RailLayout.parse(RailCube.TREFOIL_47).metrics().alexander) // t² − t + 1, the trefoil
println(RailLayout.parse("XSRRRSXSLLLS").metrics().alexander) // 1: a flat figure eight is unknotted
```

## Building a layout block by block

`railLayout(layout, upTo = n)` draws only the first `n` blocks, so a slider or a timeline can scrub
through how a layout goes together. Here is the trefoil after 6, 12, 18, 24, 30 and all 36 blocks:

```diffstatic_runner {data-lang=kotlin screenshot="assets/rail_cube/building.png" alt="Six panels of the trefoil layout growing: a few blocks around the cross, then a run along the floor, up a wall and over the top, until the last panel shows the closed circuit with its orange close calls" wait="6.0" capture="box" open-outputs="true" padding="20" name="rail-cube-building" embed=true}
import afield.geometry.railcube.*

val layout = RailLayout.parse(RailCube.TREFOIL_47)
three(name = "rail-building", width = 960, height = 560) {
    columns(3)
    for ((k, n) in [6, 12, 18, 24, 30, 36].withIndex()) {
        panel(title = "$n blocks", caption = layout.letters.take(n), camera = RailCubeDrawing.camera())
        railLayout(layout, upTo = n, panel = k)
    }
}
```

## Searching for layouts

`RailCubeSearch` finds every layout a set of blocks can make. It is a depth-first search that
places one block at a time from the cross and backs out of a branch as soon as the circuit can no
longer close:

- a block that overlaps track or the train's clearance;
- the cross further away than the remaining blocks can travel;
- the wrong parity: every block moves the train to a cube of the other checkerboard colour;
- too few curves left to turn the train back to its starting orientation;
- with six blocks or fewer left, only the precomputed endings that land exactly on the start with
  exactly the blocks in hand are tried.

Here it finds all four layouts of four straights, three left and three right curves and two
outside curves, each drawn with its score:

```diffstatic_runner {data-lang=kotlin screenshot="assets/rail_cube/small_set.png" alt="Four panels, each a small layout of a dozen blocks standing upright as a figure eight: a loop of blue left curves above a loop of green right curves, crossing at the yellow cross, some with violet edge-dropping curves; each titled with its letters and scored underneath" wait="6.0" capture="box" open-outputs="true" padding="20" name="rail-cube-small-set" embed=true}
import afield.geometry.railcube.*

val search = RailCubeSearch(RailInventory(s = 4, l = 3, r = 3, i = 0, o = 2))
search.runToEnd()
three(name = "rail-small-set", width = 960, height = 520) {
    columns(2)
    for ((k, found) in search.solutions.withIndex()) {
        val layout = RailLayout.parse(found.route)
        panel(title = found.route, caption = "${layout.metrics()}", camera = RailCubeDrawing.camera())
        railLayout(layout, panel = k)
    }
}
println("${search.solutionCount} layouts, ${search.nodes} blocks tried")
```

A layout and its reversal (read backwards, with left and right swapped) are both found, so these
counts are of layouts with a direction; the source page counts the pair once.

The full boxed set has about fourteen billion layouts. At roughly fifteen million blocks tried
per second, you can exhaust a smaller set quite quickly. These counts
come from running each search to the end:

| Set | Layouts | Blocks tried |
| --- | ---: | ---: |
| S4 L3 R3 | 1 | 435 |
| S4 L3 R3 O2 | 4 | 12,550 |
| S4 L3 R3 I2 | 4 | 12,592 |
| S4 L1 R3 I4 | 1 | 8,970 |
| S8 L2 R2 I6 O2 | 0 | 298,678,386 |
| S8 L3 R3 I4 O2 | 5,328 | 701,465,247 |

With `mode = RailCubeSearch.Mode.BEST` the search keeps only the best score, and drops any branch
whose best possible score (every remaining curve a new orientation, every train cube a close call,
plus the knot) cannot beat it. `prefix` fixes the first blocks after the cross, so the search
finishes a partial layout. Given the first 21 blocks of the trefoil, written in the source page's
canonical form, it finds the only way to finish it, worth 47:

```diffstatic {data-lang=kotlin}
import afield.geometry.railcube.*

val start = "SILISISOLILLSXSORRSRS"
val best = RailCubeSearch(RailInventory.STANDARD, mode = RailCubeSearch.Mode.BEST, prefix = start)
best.runToEnd()
println("${best.bestScore}: ${best.solutions.map { it.route }}")
```

## Watching the search

The search runs a bounded amount of work per call to `step`, so a box can run it inside
`frames { }` and draw as it goes. This box exhausts the S8 L3 R3 I4 O2 set, showing the branch it
is on and the latest layout found:

```diffstatic {data-lang=kotlin}
import afield.geometry.railcube.*

val search = RailCubeSearch(RailInventory(8, 3, 3, 4, 2), keep = 64)

fun draw() {
    val partial = RailLayout.parse(search.currentRoute())
    val latest = search.solutions.lastOrNull()?.let { RailLayout.parse(it.route) }
    three(name = "rail-search", width = 900, height = 440) {
        columns(2)
        panel(
            title = "searching: ${partial.letters}",
            caption = "%,d blocks tried".format(search.nodes),
            camera = RailCubeDrawing.camera(),
        )
        railLayout(partial, closeCalls = false, panel = 0)
        panel(
            title = "layouts found: ${search.solutionCount}",
            caption = latest?.letters ?: "none yet",
            camera = RailCubeDrawing.camera(),
        )
        if (latest != null) railLayout(latest, panel = 1)
    }
}

var k = 0
frames {
    while (search.step(400_000)) {
        if (k++ % 15 == 0) draw()
        frame()
    }
    draw()
    println("${search.solutionCount} layouts in ${search.nodes} blocks tried")
}
```

Launch the box to watch the loop carry on searching. The same box is in the
[rail_cube](agent_transcripts.md#rail_cube) starting point, with the trefoil and a slider to build
it block by block.

## Where to go next

- [Folding Hinged Cubes](hinged_cubes.md), another cube toy modelled as state plus a drawing.
- [Three.js scenes](three_output.md) for the view `railLayout` draws into: panels, cameras, labels.
- The source: Chen, [Rail Cube in Prolog](https://chen.cat/prolog/railcube/), with the full
  enumeration and its checks; and Owen Lacey's
  [Rail Cube optimisation](https://owenlacey.dev/railcube-optimisation/post), the article the
  source page builds on.
- The code: [`afield/geometry/railcube`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/geometry/railcube/RailCube.kt).
