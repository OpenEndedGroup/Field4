# Field Document: uncrossed_leapers

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 10 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 4 - five leapers on three surfaces

<!-- field-box id="ul_gallery" index="0" -->

```edn [field-box id="ul_gallery" role="properties"]
{"id" "ul_gallery" "index" 0 "name" "4 - five leapers on three surfaces" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "4 - five leapers on three surfaces" "_tombstone" false "frame" #afield/rect [60.0 900.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ul_gallery_code_.kt" "lines" 33 "characters" 1562 "sha256" "65b6b7550462efa115342230fae07783c76ef7f325b17edb0d73e04a60b079cf"}]}
```

```kotlin [field-property box="ul_gallery" name="code" path="ul_gallery_code_.kt"]
import afield.geometry.leaper.*

/*
Five leapers on three surfaces, n×n. A cylinder joins the left and right edges; a torus also
joins top and bottom. A move may leave through a joined edge and come back through the
opposite one, and "uncrossed" is judged on that surface. Dashed blue edges are joined.
*/
val n = 7
val nodeBudget = 1_000_000L
val leapers = [Leaper.KNIGHT, Leaper.CAMEL, Leaper.ZEBRA, Leaper.GIRAFFE, Leaper.ANTELOPE]
val topologies = BoardTopology.entries
val cell = 10.0
val step = n * cell + 16.0
val out = ArrayList<FLine>()
val lengths = leapers.map { ArrayList<String>() }
leapers.forEachIndexed { c, leaper -> out += leaperLabel(leaper.name, 40.0 + c * step, -6.0, 6.0) }
topologies.forEachIndexed { r, t ->
    out += leaperLabel(t.name.lowercase(), 0.0, r * step + n * cell / 2, 5.0)
    leapers.forEachIndexed { c, leaper ->
        val board = LeaperBoard(n, n, leaper, t)
        val result = board.bestUncrossedPath(nodeBudget = nodeBudget, rounds = 300)
        val x = 40.0 + c * step
        val y = r * step
        out += result.best?.uncrossedTile(cell, x, y) ?: board.boardLines(cell, x, y)
        lengths[c] += "${result.length}${if (result.exhaustive) "" else "?"}"
    }
}
lines(out, w = 900.0, h = 520.0, fitToSize = true)
markdown(
    "| $n×$n | rectangle | cylinder | torus |\n|---|---|---|---|\n" +
        leapers.indices.joinToString("\n") { k -> "| ${leapers[k]} | ${lengths[k].joinToString(" | ")} |" } +
        "\n\n? = not proved: the best of a $nodeBudget-step search and 300 rounds of ruin and recreate",
)
```

## 2. 8 - is my drawing an uncrossed path?

<!-- field-box id="ul_draw" index="1" -->

```edn [field-box id="ul_draw" role="properties"]
{"id" "ul_draw" "index" 1 "name" "8 - is my drawing an uncrossed path?" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "8 - is my drawing an uncrossed path?" "_tombstone" false "frame" #afield/rect [760.0 2900.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ul_draw_code_.kt" "lines" 68 "characters" 2729 "sha256" "469dd7a682014d11ba364b3bd4c6d32b18ccc240e552df2e74625ecb2fa4e80e"}]}
```

```kotlin [field-property box="ul_draw" name="code" path="ul_draw_code_.kt"]
import afield.geometry.leaper.*

/*
Draw a knight path on the board this box puts on the drawing layer (Alt+D, then the pen),
one stroke through the centres of the squares, and run the box again. It reads the newest
hand-drawn stroke over the board, snaps it to squares and says whether it is a legal
uncrossed path. Until you draw one it checks a demonstration stroke of its own.
*/
val n = 6
val cell = 40.0
val left = frame.x + frame.w + 60.0
val top = frame.y
val board = LeaperBoard(n, n)
// The newest hand-drawn stroke that lies over the board (with a square's slack all round).
val drawn =
    notation.strokes.lastOrNull { m ->
        val b = m.bounds
        m.handDrawn &&
            b.x >= left - cell &&
            b.y >= top - cell &&
            b.x + b.w <= left + (n + 1) * cell &&
            b.y + b.h <= top + (n + 1) * cell
    }
// The demonstration: a1 b3 c5 e4 c3 d5 — the last move crosses the third.
val demoCells = intArrayOf(0, 13, 26, 22, 14, 27)
notation("board") {
    stroke = "#5c7cfa"
    for (i in 0 until n) for (j in 0 until n) if ((i + j) % 2 == 0) {
        rect(left + i * cell, top + j * cell, cell, cell, fill = "#dbe4ff", stroke = "transparent")
    }
    rect(left, top, n * cell, n * cell, fill = "transparent")
    if (drawn == null) {
        // Twelve samples along each move, the way a pen stroke records points.
        fun centreX(c: Int) = left + (c % n + 0.5) * cell
        fun centreY(c: Int) = top + (c / n + 0.5) * cell
        val samples = ArrayList<Vec2>()
        for (i in 0 until demoCells.size - 1) for (k in 0 until 12) {
            val t = k / 12.0
            val from = demoCells[i]
            val to = demoCells[i + 1]
            samples +=
                vec(
                    centreX(from) + (centreX(to) - centreX(from)) * t,
                    centreY(from) + (centreY(to) - centreY(from)) * t,
                )
        }
        samples += vec(centreX(demoCells.last()), centreY(demoCells.last()))
        stroke(samples, name = "demo path", stroke = "#e8590c")
    }
}
val mark = drawn ?: notation.named("demo path")!!
val pts = mark.points
val cells = board.readDrawnPath(
    pts.map { it.x.toDouble() }.toDoubleArray(),
    pts.map { it.y.toDouble() }.toDoubleArray(),
    cell,
    left,
    top,
)
val verdict = board.check(cells)
val names = cells.joinToString(" ") { board.cellName(it) }
val source = if (drawn == null) "the demonstration stroke" else "your stroke"
markdown(
    if (verdict == null)
        "**Legal.** $source visits $names: an uncrossed path of ${cells.size - 1} moves " +
            "(the longest on $n×$n is ${UNCROSSED_KNIGHT_PATH_MAXIMA[n - 1]})."
    else "**Not legal.** $source visits $names: $verdict.",
)
```

## 3. 6 - uncrossed paths into the workshop views

<!-- field-box id="ul_tours" index="2" -->

```edn [field-box id="ul_tours" role="properties"]
{"id" "ul_tours" "index" 2 "name" "6 - uncrossed paths into the workshop views" "parents" ["root"] "children" ["ul_lines" "ul_arcs"] "properties" {"children" #{#afield/box "ul_lines" #afield/box "ul_arcs"} "parents" #{#afield/box "root"} "name" "6 - uncrossed paths into the workshop views" "_tombstone" false "frame" #afield/rect [60.0 2000.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ul_tours_code_.kt" "lines" 85 "characters" 3493 "sha256" "0f38e4deab1a77cad7970fd25565fe9b38c86add13526a261d6e08b47244d166"} {"name" "preamble" "language" "text" "lines" 15 "characters" 818 "sha256" "09c867bc9bfcc70225ff505869ec5376a2aba697d306780ce2ef86693c146d7b"}]}
```

```kotlin [field-property box="ul_tours" name="code" path="ul_tours_code_.kt"]
import afield.geometry.leaper.*
import kotlin.random.Random

// Longest uncrossed knight paths and the longest closed one on 7×7, published under the knight-tour workshop's
// property names, so the workshop's line and arc views connected below draw them unchanged.
val w = 7
val cell = 10.0
val board = LeaperBoard(w, w)
/*
Row 1: four 24-move paths (the proved maximum) of different shapes, not turns or reflections of
one another: the first four distinct results from seeds 1, 2, 3, ..., each search stopping at its
first 24-move path. Row 2: the 24-move closed path, with its first square repeated at the end
so the closing move is drawn. Forty seeds find just one shape of it.
*/
val paths =
    generateSequence(1) { it + 1 }
        .map { seed -> board.longestUncrossedPath(random = Random(seed), atLeast = 23, stopAt = 24).best!! }
        .distinctBy { it.shapeKey() }
        .take(4)
        .toList()
val cycle = board.longestUncrossedPath(closed = true, random = Random(1), atLeast = 23, stopAt = 24).best!!
val rows = [paths.map { it.cells }, [cycle.cells + cycle.cells[0]]]

// Sample the circumcircle A -> B -> C, choosing the sweep that passes through B.
// Split at B so all three original points occur exactly in the sampled stroke.
fun threePointArc(
    a: Pair<Double, Double>,
    b: Pair<Double, Double>,
    c: Pair<Double, Double>,
): List<Pair<Double, Double>> {
    val (ax, ay) = a
    val bx = b.first - ax
    val by = b.second - ay
    val cx = c.first - ax
    val cy = c.second - ay
    val cross = bx * cy - by * cx
    if (abs(cross) < 1e-9) return [a, b, c]
    val bb = bx * bx + by * by
    val cc = cx * cx + cy * cy
    val ux = (bb * cy - cc * by) / (2 * cross)
    val uy = (bx * cc - cx * bb) / (2 * cross)
    val radius = hypot(ux, uy)
    val start = atan2(-uy, -ux)
    val middle = atan2(by - uy, bx - ux)
    val end = atan2(cy - uy, cx - ux)
    val tau = 2 * PI
    fun positive(angle: Double) = ((angle % tau) + tau) % tau
    val toMiddle = positive(middle - start)
    val toEnd = positive(end - start)
    val sweep = if (toMiddle <= toEnd) toEnd else toEnd - tau
    val firstSweep = if (sweep > 0) toMiddle else toMiddle - tau
    val result = mutableListOf(a)
    fun segment(angle: Double, delta: Double, endpoint: Pair<Double, Double>) {
        val steps = max(1, ceil(abs(delta) / (PI / 48)).toInt())
        for (j in 1 until steps) {
            val theta = angle + delta * j / steps
            result.add((ax + ux + radius * cos(theta)) to (ay + uy + radius * sin(theta)))
        }
        result.add(endpoint)
    }
    segment(start, firstSweep, b)
    segment(middle, sweep - firstSweep, c)
    return result
}

val arcRows = rows.map { row ->
    row.map { tour ->
        val points = tour.map { i -> ((i % w + 0.5) * cell) to ((i / w + 0.5) * cell) }
        points.windowed(3).map { q -> threePointArc(q[0], q[1], q[2]) }
    }
}
prop<List<List<IntArray>>>(knightTourRows) = rows
prop<List<List<List<List<Pair<Double, Double>>>>>>(knightArcRows) = arcRows
prop<Int>(knightBoardWidth) = w
prop<Int>(knightBoardHeight) = w
prop<Double>(knightCellSize) = cell

val gap = 12.0
val tiles =
    [paths, [cycle]].flatMapIndexed { r, row ->
        row.flatMapIndexed { c, path -> path.uncrossedTile(cell, c * (w * cell + gap), r * (w * cell + gap)) }
    }
lines(tiles, fitToSize = true)
println("Published ${paths.size} differently shaped 24-move paths and the 24-move closed path on 7×7.")
children.forEach { it.begin() }
```

```text [field-property box="ul_tours" name="preamble"]
var Box.knightTourRows by Inheritance<List<List<IntArray>>>() /**/
val Once.knightTourRows by Onceing<List<List<IntArray>>>() /**/
val Why.knightTourRows by Whying() /**/
var Box.knightArcRows by Inheritance<List<List<List<List<Pair<Double, Double>>>>>>() /**/
val Once.knightArcRows by Onceing<List<List<List<List<Pair<Double, Double>>>>>>() /**/
val Why.knightArcRows by Whying() /**/
var Box.knightBoardWidth by Inheritance<Int>() /**/
val Once.knightBoardWidth by Onceing<Int>() /**/
val Why.knightBoardWidth by Whying() /**/
var Box.knightBoardHeight by Inheritance<Int>() /**/
val Once.knightBoardHeight by Onceing<Int>() /**/
val Why.knightBoardHeight by Whying() /**/
var Box.knightCellSize by Inheritance<Double>() /**/
val Once.knightCellSize by Onceing<Double>() /**/
val Why.knightCellSize by Whying() /**/
```

## 4. 6b - workshop perpendicular arcs

<!-- field-box id="ul_arcs" index="3" -->

### Narrative

From `code`

Uniform scale about each triple's original B. 1.0 restores the source arcs.

```edn [field-box id="ul_arcs" role="properties"]
{"id" "ul_arcs" "index" 3 "name" "6b - workshop perpendicular arcs" "parents" ["root" "ul_tours"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "ul_tours"} "name" "6b - workshop perpendicular arcs" "_tombstone" false "frame" #afield/rect [1460.0 2000.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ul_arcs_code_.kt" "lines" 118 "characters" 4147 "sha256" "f1c17ff13721782dd3c791010d6c035fa30466b15958821b6123e8a27c5b1a2a"} {"name" "preamble" "language" "text" "lines" 15 "characters" 1088 "sha256" "a62fc5f26344432de7425a68fdd0de7f6c331dadafd8cb8e8441949915ffb4f3"}]}
```

```kotlin [field-property box="ul_arcs" name="code" path="ul_arcs_code_.kt"]
// Uniform scale about each triple's original B. 1.0 restores the source arcs.
val arcScale = 0.5
// Signed shift along the original A-to-C normal, applied after scaling.
val arcPush = 0.0
require(arcScale > 0.0)
val boardWidth = knightBoardWidth
val boardHeight = knightBoardHeight
val cell = knightCellSize
val boardW = boardWidth * cell
val boardH = boardHeight * cell
val gap = 12.0

// B is tour[k+1], not the midpoint of the sampled arc's list.
val arcCentres = knightArcRows.mapIndexed { r, row ->
    row.mapIndexed { t, arcs ->
        val tour = knightTourRows[r][t]
        check(arcs.size == tour.size - 2)
        arcs.indices.map { k ->
            val b = tour[k + 1]
            ((b % boardWidth + 0.5) * cell) to ((b / boardWidth + 0.5) * cell)
        }
    }
}
val arcOffsets = knightArcRows.map { row ->
    row.map { arcs ->
        arcs.map { arc ->
            val dx = arc.last().first - arc.first().first
            val dy = arc.last().second - arc.first().second
            val length = hypot(dx, dy)
            require(length > 1e-9)
            (-dy / length * arcPush) to (dx / length * arcPush)
        }
    }
}
// Reuse the parent's sampling without mutating it or fitting circles again.
val scaledRows = knightArcRows.mapIndexed { r, row ->
    row.mapIndexed { t, arcs ->
        arcs.mapIndexed { k, arc ->
            val b = arcCentres[r][t][k]
            val offset = arcOffsets[r][t][k]
            arc.map { p ->
                (b.first + arcScale * (p.first - b.first) + offset.first) to
                    (b.second + arcScale * (p.second - b.second) + offset.second)
            }
        }
    }
}

var checkedArcs = 0
var maxScaleError = 0.0
var maxAnchorError = 0.0
knightArcRows.forEachIndexed { r, row ->
    row.forEachIndexed { t, arcs ->
        arcs.forEachIndexed { k, arc ->
            val b = arcCentres[r][t][k]
            val offset = arcOffsets[r][t][k]
            val shiftedB = (b.first + offset.first) to (b.second + offset.second)
            val scaled = scaledRows[r][t][k]
            check(scaled.size == arc.size)
            val bIndex = arc.indexOf(b)
            check(bIndex >= 0) { "The source arc must contain B exactly" }
            val anchorError = hypot(scaled[bIndex].first - shiftedB.first, scaled[bIndex].second - shiftedB.second)
            maxAnchorError = max(maxAnchorError, anchorError)
            scaled.zip(arc).forEach { (q, p) ->
                val error = abs(
                    hypot(q.first - shiftedB.first, q.second - shiftedB.second) -
                        arcScale * hypot(p.first - b.first, p.second - b.second),
                )
                maxScaleError = max(maxScaleError, error)
                check(error < 1e-9)
            }
            check(anchorError < 1e-9)
            checkedArcs++
        }
    }
}

val tiles = scaledRows.flatMapIndexed { r, row ->
    row.flatMapIndexed { t, arcs ->
        val background = fline {
            moveTo(0, 0)
            lineTo(boardW, 0)
            lineTo(boardW, boardH)
            lineTo(0, boardH)
            close()
            filled = true
            stroked = false
            color = vec(1.0, 1.0, 1.0, 0.06)
        }
        val path = fline {
            for (arc in arcs) arc.forEachIndexed { k, p ->
                if (k == 0) moveTo(p.first, p.second) else lineTo(p.first, p.second)
            }
            thickness = 0.7
            color = vec(0.98, 0.85, 0.3, 0.8)
        }
        val offset = vec(t * (boardW + gap), r * (boardH + gap) + 24.0, 0.0)
        listOf(background, path).map { it + offset }
    }
}
val title =
    afield.ai.learning.pen.HersheyFont.load("futural")
        .text("Arc scale / " + arcScale + " about B / push " + arcPush, size = 7.0)
        .apply {
            thickness = 0.5
            color = vec(0.85, 0.85, 0.85, 1.0)
        }
lines(listOf(title) + tiles, w = 900.0, h = 500.0, fitToSize = true)
println(
    "Scaled " +
        checkedArcs +
        " arcs about B by " +
        arcScale +
        ". Maximum scale error: " +
        maxScaleError +
        "; B anchor error: " +
        maxAnchorError,
)
```

```text [field-property box="ul_arcs" name="preamble"]
var Box.knightTourRows by Inheritance<List<List<IntArray>>>() /*from:ul_tours*/ /**/
val Once.knightTourRows by Onceing<List<List<IntArray>>>() /*from:ul_tours*/ /**/
val Why.knightTourRows by Whying() /*from:ul_tours*/ /**/
var Box.knightArcRows by Inheritance<List<List<List<List<Pair<Double, Double>>>>>>() /*from:ul_tours*/ /**/
val Once.knightArcRows by Onceing<List<List<List<List<Pair<Double, Double>>>>>>() /*from:ul_tours*/ /**/
val Why.knightArcRows by Whying() /*from:ul_tours*/ /**/
var Box.knightBoardWidth by Inheritance<Int>() /*from:ul_tours*/ /**/
val Once.knightBoardWidth by Onceing<Int>() /*from:ul_tours*/ /**/
val Why.knightBoardWidth by Whying() /*from:ul_tours*/ /**/
var Box.knightBoardHeight by Inheritance<Int>() /*from:ul_tours*/ /**/
val Once.knightBoardHeight by Onceing<Int>() /*from:ul_tours*/ /**/
val Why.knightBoardHeight by Whying() /*from:ul_tours*/ /**/
var Box.knightCellSize by Inheritance<Double>() /*from:ul_tours*/ /**/
val Once.knightCellSize by Onceing<Double>() /*from:ul_tours*/ /**/
val Why.knightCellSize by Whying() /*from:ul_tours*/ /**/
```

## 5. 5 - how much of the board each leaper covers

<!-- field-box id="ul_sweep" index="4" -->

```edn [field-box id="ul_sweep" role="properties"]
{"id" "ul_sweep" "index" 4 "name" "5 - how much of the board each leaper covers" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "5 - how much of the board each leaper covers" "_tombstone" false "frame" #afield/rect [760.0 900.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ul_sweep_code_.kt" "lines" 74 "characters" 2782 "sha256" "7b6f5e9db308ba26b7617312792ff77a496a340e20e83f8940f3fc28777ee2d3"}]}
```

```kotlin [field-property box="ul_sweep" name="code" path="ul_sweep_code_.kt"]
import afield.geometry.leaper.*

/*
How much of the board each leaper can cover without crossing itself: the share of the n×n
squares its longest uncrossed path visits, for n = 4..9, on each surface. A hollow dot is a
best-found value (the search ran out of budget), a filled one is proved.
*/
val sizes = 4..9
val nodeBudget = 200_000L
val leapers = [Leaper.KNIGHT, Leaper.CAMEL, Leaper.ZEBRA, Leaper.GIRAFFE, Leaper.ANTELOPE]
val colours = [
    vec(0.98, 0.85, 0.3, 1.0),
    vec(0.45, 0.8, 1.0, 1.0),
    vec(0.95, 0.45, 0.45, 1.0),
    vec(0.6, 0.9, 0.5, 1.0),
    vec(0.8, 0.6, 1.0, 1.0),
]
val panelW = 150.0
val panelH = 100.0
val out = ArrayList<FLine>()
val table = StringBuilder(
    "| surface | leaper | " +
        sizes.joinToString(" | ") { "$it×$it" } +
        " |\n|---|---|" +
        sizes.joinToString("") { "---|" } +
        "\n",
)
BoardTopology.entries.forEachIndexed { p, t ->
    val ox = p * (panelW + 30.0)
    out += fline {
        moveTo(ox, 0.0)
        lineTo(ox, panelH)
        lineTo(ox + panelW, panelH)
        color = vec(1.0, 1.0, 1.0, 0.5)
        thickness = 0.8
    }
    out += leaperLabel(t.name.lowercase(), ox + 4.0, -6.0, 6.0)
    out += leaperLabel("100%", ox - 22.0, 2.0, 4.0)
    out += leaperLabel("n = ${sizes.first}", ox, panelH + 9.0, 4.0)
    out += leaperLabel("${sizes.last}", ox + panelW - 4.0, panelH + 9.0, 4.0)
    leapers.forEachIndexed { k, leaper ->
        val results = sizes.map { n ->
            LeaperBoard(n, n, leaper, t).bestUncrossedPath(nodeBudget = nodeBudget, rounds = 100, nodesPerRound = 4_000)
        }
        val pts = results.mapIndexed { i, r ->
            val share = (if (r.best == null) 0.0 else r.length + 1.0) / (r.board.cells)
            Triple(ox + i * panelW / (sizes.count() - 1), panelH * (1 - share), r)
        }
        out += fline {
            pts.forEachIndexed { i, (x, y, _) -> if (i == 0) moveTo(x, y) else lineTo(x, y) }
            color = colours[k]
            thickness = 1.2
        }
        pts.forEach { (x, y, r) ->
            out += fline {
                circle(x, y, 2.2)
                color = colours[k]
                filled = r.exhaustive
                thickness = 1.0
            }
        }
        table.append(
            "| ${t.name.lowercase()} | ${leaper.name} | " +
                results.joinToString(" | ") { "${it.length}${if (it.exhaustive) "" else "?"}" } +
                " |\n",
        )
    }
}
leapers.forEachIndexed { k, leaper -> out += leaperLabel(leaper.name, k * 70.0, panelH + 24.0, 5.0, colours[k]) }
lines(out, w = 900.0, h = 260.0, fitToSize = true)
markdown(
    table.toString() +
        "\nMoves in the longest path found; ? = not proved (best of a $nodeBudget-step search and 100 rounds of ruin and recreate).",
)
```

## 6. 3 - longest uncrossed knight cycles

<!-- field-box id="ul_cycles" index="5" -->

```edn [field-box id="ul_cycles" role="properties"]
{"id" "ul_cycles" "index" 5 "name" "3 - longest uncrossed knight cycles" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "3 - longest uncrossed knight cycles" "_tombstone" false "frame" #afield/rect [1460.0 60.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ul_cycles_code_.kt" "lines" 23 "characters" 944 "sha256" "e147541b05854c13232b37ac94f13bc70e70366f6089bf13b447c4586cbf5513"}]}
```

```kotlin [field-property box="ul_cycles" name="code" path="ul_cycles_code_.kt"]
import afield.geometry.leaper.*

/*
Closed paths: the path must come back to its first square, and the closing move may not
cross anything either. Up to 7×7 the search is exhaustive; 8×8 to 10×10 use ruin and
recreate. The known maxima are OEIS A157416.
*/
val sizes = 4..10
val cell = 10.0
var x = 0.0
val results = sizes.map { n -> LeaperBoard(n, n).bestUncrossedPath(closed = true, nodeBudget = 3_000_000) }
val tiles = results.flatMap { r ->
    val tile = r.best!!.uncrossedTile(cell, x, 0.0) + leaperLabel("${r.board.w}×${r.board.w}  ${r.length}", x, -4.0)
    x += r.board.w * cell + 14.0
    tile
}
lines(tiles, w = 900.0, h = 200.0, fitToSize = true)
markdown(
    "| board | moves found | A157416 | proved |\n|---|---|---|---|\n" +
        results.joinToString("\n") { r ->
            "| ${r.board.w}×${r.board.w} | ${r.length} | ${UNCROSSED_KNIGHT_CYCLE_MAXIMA[r.board.w - 1]} | ${if (r.exhaustive) "yes" else "no"} |"
        },
)
```

## 7. 2 - 8×8 and 9×9 against the known optimum

<!-- field-box id="ul_big" index="6" -->

```edn [field-box id="ul_big" role="properties"]
{"id" "ul_big" "index" 6 "name" "2 - 8×8 and 9×9 against the known optimum" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 - 8×8 and 9×9 against the known optimum" "_tombstone" false "frame" #afield/rect [760.0 60.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ul_big_code_.kt" "lines" 28 "characters" 1191 "sha256" "21e50bdd99687bb18c8ac8006de05658f162fc46986fca0e169fb1f9e34f5c14"}]}
```

```kotlin [field-property box="ul_big" name="code" path="ul_big_code_.kt"]
import afield.geometry.leaper.*
import kotlin.random.Random

/*
Past 7×7 a proof takes minutes (35 on 8×8 needs 337 million search steps), so this box uses
ruin and recreate: cut a random tail off the best path so far and regrow it with a short
search, 1000 times. It is not a proof, and where it ends depends on the seed, so each board
gets four seeds; the best is drawn, against the known optimum, 35 and 47. Eight searches hold
the Runloop for longer than Field's 30 s default, so the box allows itself three minutes.
*/
watchdog = 180
val seeds = 1..4
val cell = 10.0
var x = 0.0
val tiles = ArrayList<FLine>()
for (n in [8, 9]) {
    val board = LeaperBoard(n, n)
    val runs = seeds.map { s -> board.longUncrossedPath(random = Random(s)) }
    val best = runs.maxBy { it.length }
    val known = UNCROSSED_KNIGHT_PATH_MAXIMA[n - 1]
    tiles += best.best!!.uncrossedTile(cell, x, 0.0)
    tiles += leaperLabel("$n×$n  ${best.length} of $known", x, -4.0)
    x += n * cell + 16.0
    println(
        "$n×$n: seeds $seeds reach ${runs.map { it.length }} moves (known optimum $known), ${runs.sumOf { it.millis }} ms in all",
    )
}
lines(tiles, w = 700.0, h = 360.0, fitToSize = true)
```

## 8. 6a - workshop line experiments

<!-- field-box id="ul_lines" index="7" -->

### Narrative

From `code`

Zipped layers: use [a, b, c] or a scalar. Short lists hold their last value.
All geometry parameters are deliberately UNCLAMPED.
Trims are fractions of the original move removed from each end.

```edn [field-box id="ul_lines" role="properties"]
{"id" "ul_lines" "index" 7 "name" "6a - workshop line experiments" "parents" ["root" "ul_tours"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "ul_tours"} "name" "6a - workshop line experiments" "_tombstone" false "frame" #afield/rect [760.0 2000.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ul_lines_code_.kt" "lines" 154 "characters" 6745 "sha256" "0f9ee3f919259df6df3a1b8db8543c1cb9e229e603083368c4040905d5e075d8"} {"name" "preamble" "language" "text" "lines" 15 "characters" 1088 "sha256" "a62fc5f26344432de7425a68fdd0de7f6c331dadafd8cb8e8441949915ffb4f3"}]}
```

```kotlin [field-property box="ul_lines" name="code" path="ul_lines_code_.kt"]
/*
Zipped layers: use [a, b, c] or a scalar. Short lists hold their last value.
All geometry parameters are deliberately UNCLAMPED.
Trims are fractions of the original move removed from each end.
*/
val startTrim = [0]
val endTrim = [0]
val nextPull = [5.0]
val previousPull = [-15.0, -10.0, -5.0, 0, 5.0, 10.0, 15.0]
val rotationRadians = [0]
val perpendicularOffset = [0.0]
val alongSlide = 7 { it * 4 }
val strokeWidth = 7 { 1 / (1 + it.d) }
val gap = 12.0
val cell = knightCellSize
val w = knightBoardWidth
val h = knightBoardHeight
val boardW = w * cell
val boardH = h * cell

data class StrokeParameters(
    val startTrim: Double = 0.0,
    val endTrim: Double = 0.0,
    val nextPull: Double = 0.0,
    val previousPull: Double = 0.0,
    val rotation: Double = 0.0,
    val offset: Double = 0.0,
    val slide: Double = 0.0,
)
data class QuadraticStroke(val start: Vector2f, val control: Vector2f, val end: Vector2f)
// Convert only at the parameter boundary; geometry stays strongly typed.
fun parameterValues(value: Any): List<Double> = when (value) {
    is Number -> [value.toDouble()]
    is List<*> -> {
        require(value.isNotEmpty()) { "Parameter lists need at least one value." }
        value.map {
            require(it is Number) { "Parameter values must be numbers." }
            it.toDouble()
        }
    }
    else -> error("Use a number or a nonempty list of numbers.")
}
fun held(values: List<Double>, index: Int) = values.getOrElse(index) { values.last() }
val channels = [startTrim, endTrim, nextPull, previousPull, rotationRadians, perpendicularOffset, alongSlide, strokeWidth].map {
    parameterValues(it)
}
val layerCount = channels.maxOf { it.size }
val parameterSets =
    (0 until layerCount).map { i ->
        StrokeParameters(
            held(channels[0], i),
            held(channels[1], i),
            held(channels[2], i),
            held(channels[3], i),
            held(channels[4], i),
            held(channels[5], i),
            held(channels[6], i),
        )
    }
val layerWidths = (0 until layerCount).map { held(channels[7], it) }
// Hold-last and scalar checks, including deliberately out-of-range values.
check(parameterValues(-1.0) == [-1.0])
check((0..3).map { held(parameterValues([11.0, -1.0]), it) } == [11.0, -1.0, -1.0, -1.0])
check((0..2).map { held(parameterValues(4.0), it) } == [4.0, 4.0, 4.0])

/*
For move A->B, previous means the point before A; next means the point after B.
Control pulls use unit directions from the trimmed midpoint to those ORIGINAL neighbours.
Zero-length pull directions contribute zero; neither pulls nor trims are restricted.
*/
fun makeStroke(a: Vector2f, b: Vector2f, previous: Vector2f?, next: Vector2f?, p: StrokeParameters): QuadraticStroke {
    val delta = b - a
    val start = a + delta * p.startTrim
    val end = b - delta * p.endTrim
    val middle = (start + end) * 0.5
    var control = middle
    if (next != null) control = control + (next - middle).normalized(1e-12f) * p.nextPull
    if (previous != null) control = control + (previous - middle).normalized(1e-12f) * p.previousPull
    // Axes follow the ORIGINAL A->B orientation, then rotate. Over-trimming does not flip them.
    val rotation = quat(p.rotation)
    val axis = delta.normalized(1e-12f) * rotation
    val normal = vec(-axis.y(), axis.x())
    val translation = normal * p.offset + axis * p.slide
    fun transform(q: Vector2f) = middle + (q - middle) * rotation + translation
    return QuadraticStroke(transform(start), transform(control), transform(end))
}

// Mathematical checks include extension, reversed endpoints and parameters outside [0,1].
fun near(a: Vector2f, b: Vector2f) = (a - b).length() < 1e-5
val aTest = vec(0.0, 0.0)
val bTest = vec(10.0, 0.0)
val identity = makeStroke(aTest, bTest, null, null, StrokeParameters())
check(near(identity.start, aTest) && near(identity.end, bTest) && near(identity.control, vec(5.0, 0.0)))
val extended = makeStroke(aTest, bTest, null, null, StrokeParameters(startTrim = -1.0, endTrim = -1.0))
check(near(extended.start, vec(-10.0, 0.0)) && near(extended.end, vec(20.0, 0.0)))
val reversed = makeStroke(aTest, bTest, null, null, StrokeParameters(startTrim = 2.0, endTrim = 2.0))
check(near(reversed.start, vec(20.0, 0.0)) && near(reversed.end, vec(-10.0, 0.0)))
val moved = makeStroke(aTest, bTest, null, null, StrokeParameters(rotation = PI / 2, offset = 2.0, slide = 3.0))
check(near(moved.start, vec(3.0, -2.0)) && near(moved.end, vec(3.0, 8.0)))
val pulled = makeStroke(aTest, bTest, null, vec(10.0, 10.0), StrokeParameters(nextPull = 11.0))
check(abs((pulled.control - vec(5.0, 0.0)).length() - 11.0) < 1e-5)
val pushed = makeStroke(aTest, bTest, vec(0.0, 10.0), null, StrokeParameters(previousPull = -11.0))
check(near(pushed.control, vec(5.0, 0.0) + (vec(5.0, -10.0).normalized(1e-12f) * 11.0)))

val pointRows = knightTourRows.map { row ->
    row.map { tour ->
        tour.map { i -> vec((i % w + 0.5) * cell, (i / w + 0.5) * cell) }
    }
}
val strokeRows = pointRows.map { row ->
    row.map { points ->
        parameterSets.map { parameters ->
            (0 until points.size - 1).map { k ->
                makeStroke(points[k], points[k + 1], points.getOrNull(k - 1), points.getOrNull(k + 2), parameters)
            }
        }
    }
}
val tiles = strokeRows.flatMapIndexed { r, row ->
    row.flatMapIndexed { c, layers ->
        val background = fline {
            moveTo(0, 0)
            lineTo(boardW, 0)
            lineTo(boardW, boardH)
            lineTo(0, boardH)
            close()
            filled = true
            stroked = false
            color = vec(1.0, 1.0, 1.0, 0.06)
        }
        val paths = layers.mapIndexed { layerIndex, strokes ->
            fline {
                for (q in strokes) {
                    moveTo(q.start.x, q.start.y)
                    // Exact quadratic represented as a cubic (no sampling approximation).
                    val c1 = q.start + (q.control - q.start) * (2.0 / 3.0)
                    val c2 = q.end + (q.control - q.end) * (2.0 / 3.0)
                    cubicTo(c1.x, c1.y, c2.x, c2.y, q.end.x, q.end.y)
                }
                thickness = layerWidths[layerIndex]
                color = vec(9.98 / (10 + r + c), 0.65, 0.3, 0.9)
            }
        }
        (listOf(background) + paths).map { it + vec(c * (w * cell + gap), r * (h * cell + gap), 0.0) }
    }
}
lines(*tiles.toTypedArray(), fitToSize = true)
println(
    "Parametric quadratic moves: " +
        strokeRows.sumOf { row -> row.sumOf { layers -> layers.sumOf { it.size } } } +
        ". " +
        parameterSets +
        ". Layers: $layerCount. Unclamped geometry and hold-last checks passed; inherited tours unchanged.",
)
```

```text [field-property box="ul_lines" name="preamble"]
var Box.knightTourRows by Inheritance<List<List<IntArray>>>() /*from:ul_tours*/ /**/
val Once.knightTourRows by Onceing<List<List<IntArray>>>() /*from:ul_tours*/ /**/
val Why.knightTourRows by Whying() /*from:ul_tours*/ /**/
var Box.knightArcRows by Inheritance<List<List<List<List<Pair<Double, Double>>>>>>() /*from:ul_tours*/ /**/
val Once.knightArcRows by Onceing<List<List<List<List<Pair<Double, Double>>>>>>() /*from:ul_tours*/ /**/
val Why.knightArcRows by Whying() /*from:ul_tours*/ /**/
var Box.knightBoardWidth by Inheritance<Int>() /*from:ul_tours*/ /**/
val Once.knightBoardWidth by Onceing<Int>() /*from:ul_tours*/ /**/
val Why.knightBoardWidth by Whying() /*from:ul_tours*/ /**/
var Box.knightBoardHeight by Inheritance<Int>() /*from:ul_tours*/ /**/
val Once.knightBoardHeight by Onceing<Int>() /*from:ul_tours*/ /**/
val Why.knightBoardHeight by Whying() /*from:ul_tours*/ /**/
var Box.knightCellSize by Inheritance<Double>() /*from:ul_tours*/ /**/
val Once.knightCellSize by Onceing<Double>() /*from:ul_tours*/ /**/
val Why.knightCellSize by Whying() /*from:ul_tours*/ /**/
```

## 9. 1 - longest uncrossed knight paths

<!-- field-box id="ul_knight" index="8" -->

```edn [field-box id="ul_knight" role="properties"]
{"id" "ul_knight" "index" 8 "name" "1 - longest uncrossed knight paths" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 - longest uncrossed knight paths" "_tombstone" false "frame" #afield/rect [60.0 60.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ul_knight_code_.kt" "lines" 21 "characters" 921 "sha256" "8ea643ed7a2f53a277ac313c06c9370e0b9179495668cdc54c84bc3c9779c221"}]}
```

```kotlin [field-property box="ul_knight" name="code" path="ul_knight_code_.kt"]
import afield.geometry.leaper.*

// The longest uncrossed knight path on each board from 3×3 to 7×7, by exhaustive search.
// The table sets each result beside OEIS A003192, the known maxima.
val sizes = 3..7
val cell = 10.0
var x = 0.0
val results = sizes.map { n -> LeaperBoard(n, n).longestUncrossedPath() }
val tiles = results.flatMap { r ->
    val tile = r.best!!.uncrossedTile(cell, x, 0.0) + leaperLabel("${r.board.w}×${r.board.w}  ${r.length}", x, -4.0)
    x += r.board.w * cell + 14.0
    tile
}
lines(tiles, w = 900.0, h = 230.0, fitToSize = true)
markdown(
    "| board | moves found | A003192 | proved | nodes searched | ms |\n|---|---|---|---|---|---|\n" +
        results.joinToString("\n") { r ->
            "| ${r.board.w}×${r.board.w} | ${r.length} | ${UNCROSSED_KNIGHT_PATH_MAXIMA[r.board.w - 1]} | " +
                "${if (r.exhaustive) "yes" else "no"} | ${r.nodes} | ${r.millis} |"
        },
)
```

## 10. 7 - a pen-plotter sheet

<!-- field-box id="ul_plotter" index="9" -->

```edn [field-box id="ul_plotter" role="properties"]
{"id" "ul_plotter" "index" 9 "name" "7 - a pen-plotter sheet" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "7 - a pen-plotter sheet" "_tombstone" false "frame" #afield/rect [60.0 2900.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ul_plotter_code_.kt" "lines" 20 "characters" 1005 "sha256" "a58b1c7a2c3080991dcb8cf20a552173a2c69c46dd0411676ab6715b953e3a29"}]}
```

```kotlin [field-property box="ul_plotter" name="code" path="ul_plotter_code_.kt"]
import afield.geometry.leaper.*

// A plotter sheet: the longest uncrossed knight paths on a 6×6 rectangle, cylinder and torus,
// with their labels, as stroke-only SVG (board squares left out, the joined edges kept as dashes).
val n = 6
val cell = 10.0
val sheet = ArrayList<FLine>()
BoardTopology.entries.forEachIndexed { c, t ->
    val board = LeaperBoard(n, n, Leaper.KNIGHT, t)
    val r = board.bestUncrossedPath(nodeBudget = 1_000_000)
    val x = c * (n * cell + 20.0)
    sheet += board.boardLines(cell, x, 0.0)
    sheet += r.best!!.pathLine(cell, x, 0.0)
    sheet += leaperLabel("${t.name.lowercase()}  ${r.length}${if (r.exhaustive) "" else "?"}", x, n * cell + 10.0, 5.0)
}
val svg = plotterSvg(sheet, widthMm = 297.0, heightMm = 120.0, marginMm = 12.0)
val file = java.io.File(System.getProperty("java.io.tmpdir"), "uncrossed_knights.svg")
file.writeText(svg)
display("plotter sheet", svg)
println("${svg.lines().count { it.startsWith("<path") }} pen paths, ${svg.length} bytes -> $file")
```

