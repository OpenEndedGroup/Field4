# Growing a floral alphabet

In [Filling Arbitrary Shapes with Non-Overlapping Procedural Floral Patterns](https://www.media.mit.edu/projects/non-overlapping-floral-patterns/overview/),
Lingdong Huang sends vines along the edges of a Voronoi diagram. That leaves the inside
of each cell free for a flower or a leaf. Here’s a version you can take apart in Field.

Make a chain of [connected Kotlin boxes](tour_connecting_boxes.md), one per heading,
or [download the complete Field transcript](assets/floral_patterns/FloralWalk.yaml).
Run them in order once. Then try editing **Fit** or **Bloom**. Their
[reactive properties](reactive_properties.md) let you see the change in **Draw**.
For earlier edits, rerun the chain from the box you changed.
To see the result first, [skip to the finished letter](#draw-put-the-colours-back).

For a second study, [grow a band across a rectangle and around an O](#vertebrate-and-undulate-bands).

## Scatter — Who gets the elbow room?

Throw 24 darts and keep the one furthest from its nearest neighbour. Every sixth
point makes distances to it count for less, so the next darts tend to leave it more space. Try one dart
instead of 24. Then put the darts back and make every third point heavy.

Set `count` to 72, 108 or 144. The seed stays fixed, so each denser drawing
keeps the earlier darts and adds more. `pitch` is the side of a square with the
average cell area. Use it as a ruler for the rest of the drawing.

```diffstatic {data-lang=kotlin}
// Lingdong Huang, Filling Arbitrary Shapes with Non-Overlapping Procedural Floral Patterns
// https://www.media.mit.edu/projects/non-overlapping-floral-patterns/overview/
prop<FLine>(letter) = layoutText("O", typeface("Serif", 600, bold = true)).toFLine()
val bounds = letter.fast2DBounds()
val rng = kotlin.random.Random(7)

fun dart(): Vec2 {
    repeat(10000) {
        val x = bounds.x + rng.nextDouble() * bounds.w
        val y = bounds.y + rng.nextDouble() * bounds.h
        val p = vec(x, y)
        if (letter.contains2D(p)) return p
    }
    error("Try a closed outline with more filled area")
}

val points = mutableListOf<Vec2>()
fun weight(i: Int) = if (i % 6 == 0) 2.2 else 1.0

val count = 108
repeat(count) {
    val choices = List(24) { dart() }
    points.add(
        choices.maxBy { p ->
            points.indices.minOfOrNull { i -> p.distance(points[i]) / weight(i) } ?: 0.0
        },
    )
}

prop<List<Vec2>>(sites) = points
prop<List<Double>>(weights) = points.indices.map { weight(it) }
prop<Double>(pitch) = sqrt(abs(letter.area2D()).toDouble() / count)
val dots = sites.mapIndexed { i, p -> fline { circle(p.x, p.y, 3 * weights[i]) } }
showPlane(dots + letter, width = 540, height = 420)
```

![Who gets the elbow room?](assets/floral_patterns/Scatter.svg){: style="background: #050505" }

## Divide — Cut the letter into plots

Give each dart the piece of the plane closest to it. Here we clip those
[Voronoi cells](spatial_geometry_examples.md) to the O. Keep the cells in dart order
so that the weights still belong to the right plots. The outline can be any filled
FLine. Try a bold R before trying a whole word.

```diffstatic {data-lang=kotlin}
val diagram = vec2VoronoiDiagram(sites)
val plots =
    diagram.cells
        .sortedBy { it.siteIndex }
        .map { cell ->
            val polygon = polylineFrom(cell.vertices, closed = true)
            polygon.byIntersectionWith(letter)
        }
prop<List<List<Vec2>>>(rings) = plots.map { plot ->
    plot.nodes.filterNot { it is FLine.Close }.map { vec(it.to.x, it.to.y) }.distinct()
}
showPlane(plots + pointCloudFLine(sites), width = 540, height = 420)
```

![Cut the letter into plots](assets/floral_patterns/Divide.svg){: style="background: #050505" }

## Network — Which fences can carry a vine?

Give each corner a number. The same fence turns up twice if it separates two plots,
once if it borders the letter. Field’s `GraphEdge` considers the two directions
equal. The graph keeps every shared edge. On the rim, take edges closest to
one cell width first. Once a corner has a rim edge, retire it from the free set.
A vine can follow the outline for one edge before it has to leave it.

Compare `shared + links` with `shared + rim`. Watch the gold walk in **Walk**.

```diffstatic {data-lang=kotlin}
val corners = rings.flatten().distinct()
val index = corners.withIndex().associate { it.value to it.index }
val loops = rings.map { row -> row.map { index.getValue(it) } }
val edges = loops.flatMap { loop ->
    (loop + loop.first()).zipWithNext { a, b ->
        GraphEdge(a, b, corners[a].distance(corners[b]).toDouble())
    }
}

val uses = edges.groupingBy { it }.eachCount()
val shared = uses.keys.filter { uses[it] == 2 }
val rim = uses.keys.filter { uses[it] == 1 }
val free = (shared.map { it.i } + shared.map { it.j }).toMutableSet()
val links =
    rim.sortedBy { abs(it.weight - pitch) }
        .filter { edge ->
            val keep = edge.i in free && edge.j in free
            if (keep) {
                free.remove(edge.i)
                free.remove(edge.j)
            }
            keep
        }
prop<PointGraph>(network) = PointGraph(shared + links, corners.size)
prop<List<List<Int>>>(faces) = loops
prop<List<Vec2>>(joints) = corners
showPlane([network.toFLine(joints), pointCloudFLine(joints)], width = 540, height = 420)
```

![Which fences can carry a vine?](assets/floral_patterns/Network.svg){: style="background: #050505" }

## Relax — Move a corner once

A second Voronoi diagram gives each corner a little patch of its own. Move it
partway toward the centre. A corner shared by fewer than three plots stays put
on the letter. The negative step pushes the others away from heavy dots.
Change `repeat(3)` to `repeat(0)` to see the original spacing.

```diffstatic {data-lang=kotlin}
val owners = joints.indices.map { i -> faces.indices.filter { i in faces[it] } }
var moving = joints

repeat(3) {
    val next = moving.toMutableList()
    for (cell in vec2VoronoiDiagram(moving).cells) {
        val i = cell.siteIndex
        if (owners[i].size < 3) continue

        val p = moving[i]
        val target = polylineFrom(cell.vertices).centroid2D()
        val q = Vec2(p).lerp(target, 0.35f)
        for (j in owners[i]) {
            if (weights[j] > 1 && p.distance(sites[j]) < 0.8 * pitch) q.lerp(sites[j], -0.08f)
        }
        if (letter.contains2D(q)) next[i] = q
    }
    moving = next
}

prop<List<Vec2>>(knots) = moving
prop<List<FLine>>(beds) = faces.map { face ->
    polylineFrom(face.map { knots[it] }, closed = true)
}
showPlane(beds + pointCloudFLine(sites), width = 540, height = 420)
```

![Move a corner once](assets/floral_patterns/Relax.svg){: style="background: #050505" }

## Walk — Follow the gentlest turn

At a fork, take the closest turn to `bias` first. The call to `visit` follows that
path as far as it can before coming back for the other branches. The set of visited
corners prevents loops. A sharp turn starts a fresh stroke at the fork.

The first walk is gold. Change the sign of `bias` to favour the opposite turn.
Both angles are in radians. Keep the little two-point twigs by changing the filter
from `3` to `2`.

```diffstatic {data-lang=kotlin}
val maxTurn = 1.9
val bias = 0.25
val seen = mutableSetOf<Int>()
val walks = mutableListOf<MutableList<Int>>()

fun heading(a: Int, b: Int) = atan2((knots[b].y - knots[a].y).toDouble(), (knots[b].x - knots[a].x).toDouble())
fun turn(a: Int, b: Int, c: Int): Double {
    val t = heading(b, c) - heading(a, b)
    return atan2(sin(t), cos(t))
}

fun visit(i: Int, path: MutableList<Int>) {
    seen.add(i)
    path.add(i)
    val previous = path.getOrNull(path.lastIndex - 1)
    fun bend(j: Int) = if (previous == null) 0.0 else turn(previous, i, j)
    val choices = network.neighbors(i).sortedBy { abs(bend(it) - bias) }
    for (j in choices) {
        if (j in seen) continue
        if (path.last() == i && abs(bend(j)) <= maxTurn) {
            visit(j, path)
        } else {
            val branch = mutableListOf(i)
            walks.add(branch)
            visit(j, branch)
        }
    }
}

for (i in knots.indices) {
    if (i in seen) continue
    val root = mutableListOf<Int>()
    walks.add(root)
    visit(i, root)
}

prop<List<List<Int>>>(routes) = walks.filter {
    it.size >= 3
}
println(routes.map { it.size })
val runs = routes.mapIndexed { i, path ->
    polylineFrom(path.map { knots[it] }).apply {
        color = if (i == 0) vec(1, 0.74, 0.34, 1) else vec(1, 1, 1, 0.6)
        thickness = if (i == 0) 2.5 else 1.2
    }
}
showPlane(runs, width = 540, height = 420)
```

![Follow the gentlest turn](assets/floral_patterns/Walk.svg){: style="background: #050505" }

## Smooth — Let the curve swing

Pull a Hobby spline through each walk. Compare it with
`catmullRomToBezier(path.map { knots[it] })` on exactly the same corners.
Each knot and handle near the outline moves along the nearest normal. Try
`margin = 0.0` and then `0.2 * pitch`. The inside test keeps the push on the
ink side of both contours. If a stroke still crosses a contour, give it twice
the room. This is a nudge, so intricate outlines can still need a larger gap.

```diffstatic {data-lang=kotlin}
val sage = vec(0.52, 0.78, 0.61, 1)
val margin = 0.13 * pitch

fun inside(p: Vec3, gap: Double): Vec3 {
    val edge = letter.nearestLocation(p) ?: return p
    val q = vec(p.x, p.y)
    if (letter.contains2D(q) && edge.point.distance(p) >= gap) return p
    val foot = vec(edge.point.x, edge.point.y)
    val step = edge.normal2D * gap
    return vec(if (letter.contains2D(foot + step)) foot + step else foot - step, 0)
}

prop<List<FLine>>(vines) = routes.map { path ->
    val raw = hobbySplineFrom(path.map { knots[it] })
    var curve = raw.transform { inside(it, margin) }
    if (curve.byThickening(1.8f).byDifferenceWith(letter).nodes.isNotEmpty()) {
        curve = raw.transform { inside(it, 2 * margin) }
    }
    curve.apply {
        color = sage
        thickness = 1.6
    }
}
showPlane(vines, width = 540, height = 420)
```

![Let the curve swing](assets/floral_patterns/Smooth.svg){: style="background: #050505" }

## Place — Which way does the flower face?

Take the last two corners of each long run. A big cell scores well,
especially if its centre lies straight ahead of the vine. The dot product is
the vote for looking straight ahead. Then give any remaining heavy sites a
nearby attachment of their own.

```diffstatic {data-lang=kotlin}
val middle = beds.mapIndexed { i, bed ->
    bed.centroid2D().takeIf { bed.contains2D(it) } ?: sites[i]
}
prop<List<Vec2>>(centers) = middle

val blooms = mutableMapOf<Int, Vec2>()
for ((r, path) in routes.withIndex()) {
    if (path.size < 5) continue
    val (a, b) = path.takeLast(2)
    val tangent = (knots[b] - knots[a]).normalize()
    val free = faces.indices.filter { b in faces[it] && it !in blooms }
    val best = free.maxByOrNull { i ->
        val aim = (centers[i] - knots[b]).normalize()
        abs(beds[i].area2D()) * weights[i] * (1 + tangent.dot(aim))
    }
    if (best != null && abs(beds[best].area2D()) > 0.45 * pitch * pitch) {
        val p = vines[r].nodes.last().to
        blooms[best] = vec(p.x, p.y)
    }
}
for (i in faces.indices) {
    if (weights[i] == 1.0 || i in blooms) continue
    val endsHere = faces[i].filter { k -> routes.any { k in it } }
    val start = endsHere.minByOrNull { knots[it].distance(centers[i]) }
    if (start != null) {
        val vine = vines[routes.indexOfFirst { start in it }]
        val p = vine.nearestLocation(vec(knots[start], 0))!!.point
        blooms[i] = vec(p.x, p.y)
    }
}
prop<Map<Int, Vec2>>(flowers) = blooms
val dots = flowers.keys.map { i -> centers[i] }
showPlane(vines + pointCloudFLine(dots, vec(1, 0.74, 0.34, 1), 2.0), width = 540, height = 420)
```

![Which way does the flower face?](assets/floral_patterns/Place.svg){: style="background: #050505" }

## Blade — Two points and a sideways step

Subtract the base from the tip and turn that vector a quarter turn.
Those two vectors are the ruler for all four Bézier handles. Change `0.75`
to `1.1` to give the blade a rounder shoulder. This same drawing will make
a leaf, a vein and a petal.

```diffstatic {data-lang=kotlin}
prop<(Vec2, Vec2, Double, Double) -> FLine>(blade) = { base, tip, width, bend ->
    val along = tip - base
    val across = vec(-along.y, along.x)
    fun handle(x: Double, y: Double) = vec(base + along * x + across * y, 0)

    fline {
        moveTo(base)
        cubicTo(handle(0.22, bend + width), handle(0.75, bend + width), vec(tip, 0))
        cubicTo(handle(0.75, bend - width), handle(0.22, bend - width), vec(base, 0))
        close()
    }
}

val base = vec(0, 70)
val tip = vec(200, 30)
showPlane([blade(base, tip, 0.25, 0.12)], width = 480, height = 220)
```

![Two points and a sideways step](assets/floral_patterns/Blade.svg){: style="background: #050505" }

## Reach — Where does a leaf start?

Find the stretch of vine beside a free cell. Start on the actual curve
near the middle of that edge and look past the centre for a promising tip.
Try the longest reach first. Some of these first guesses stick out. For a plot with no vine on
its edges, reach over to the closest curve.

```diffstatic {data-lang=kotlin}
val runs = routes.flatMapIndexed { r, path -> path.zipWithNext().map { it to r } }.toMap()
val axes = mutableMapOf<Int, Pair<Vec2, Vec2>>()

for ((i, face) in faces.withIndex()) {
    if (i in flowers) continue
    val edges = (face + face.first()).zipWithNext()
    val choices = edges.mapNotNull { (a, b) ->
        val r = runs[a to b] ?: runs[b to a] ?: return@mapNotNull null
        val middle = (knots[a] + knots[b]) * 0.5
        val onVine = vines[r].nearestLocation(vec(middle, 0))!!.point
        val base = vec(onVine.x, onVine.y)
        val inward = (centers[i] - base).normalize()
        val tip = face.map { knots[it] }.maxBy { (it - base).dot(inward) }
        base to tip
    }
    val best = choices.maxByOrNull { (base, tip) -> base.distance(tip) }
    if (best != null) axes[i] = best
    else {
        val center = centers[i]
        val foot =
            vines.mapNotNull { it.nearestLocation(vec(center, 0))?.point }.minByOrNull { it.distance(vec(center, 0)) }
                ?: continue
        val base = vec(foot.x, foot.y)
        val tip = face.map { knots[it] }.maxBy { it.distance(base) }
        axes[i] = base to tip
    }
}

prop<Map<Int, Pair<Vec2, Vec2>>>(leaves) = axes
val firstTry = leaves.values.map { (base, tip) -> blade(base, tip, 0.24, 0.08) }
showPlane(vines + firstTry, width = 540, height = 420)
```

![Where does a leaf start?](assets/floral_patterns/Reach.svg){: style="background: #050505" }

## Fit — Move the leaf until it fits

Pull the base and tip toward the centre a little further on each attempt.
The blade also bends less and gets narrower. Huang describes nudging the corners of a cell at the boundary. Here we also
move the leaf inside it. The difference with the cell or
the letter is a test. We keep the entire first blade that passes. If nothing
fits, leave that plot empty.

The only cut in the leaf is the vein. Change its width from `0.025` to `0.06`,
or draw `leaf` directly for a solid silhouette. The printed count tells you
how many leaves fitted.

```diffstatic {data-lang=kotlin}
val sage = vec(0.52, 0.78, 0.61, 1)
val foliage = mutableListOf<FLine>()

prop<(FLine, FLine) -> Boolean>(fits) = { drawing, bed ->
    drawing.byDifferenceWith(bed).nodes.isEmpty() && drawing.byDifferenceWith(letter).nodes.isEmpty()
}

for ((i, axis) in leaves) {
    val (stem, corner) = axis
    val center = centers[i]
    for (step in 0..12) {
        val t = step / 12f
        val base = Vec2(stem).lerp(center, 0.16f + 0.46f * t)
        val tip = Vec2(corner).lerp(center, 0.18f + 0.62f * t)
        val bend = 0.08 * (1 - t)
        val leaf = blade(base, tip, 0.24 - 0.10 * t, bend)

        if (!fits(leaf, beds[i])) continue

        val vein = blade(base, tip, 0.025, bend)
        foliage.add(
            fline {
                moveTo(stem).lineTo(base)
                color = sage
                thickness = 1.5
            },
        )
        foliage.add(
            leaf.byDifferenceWith(vein).apply {
                filled = true
                stroked = false
                color = sage
            },
        )
        break
    }
}
propDown<List<FLine>>(leafInk) = foliage
println("Fitted ${leafInk.size / 2} of ${leaves.size} leaves")
showPlane(vines + leafInk, width = 540, height = 420)
```

![Move the leaf until it fits](assets/floral_patterns/Fit.svg){: style="background: #050505" }

## Bloom — How long can a petal grow?

Send a ray out to the first fence. A broad petal can catch a corner even
when its tip is inside, so try shorter petals until one fits. Change `10` to
`17` and halve the width of the gold petals. Remove `i +` from the angle to
turn every flower the same way.

```diffstatic {data-lang=kotlin}
val heads = mutableMapOf<Int, FLine>()
val large = flowers.keys.filter { weights[it] > 1 && abs(beds[it].area2D()) > 0.62 * pitch * pitch }

for (i in flowers.keys) {
    val center = centers[i]
    val big = i in large
    val petals = if (big) 10 else 5
    val flower = FLine()
    for (j in 0 until petals) {
        val angle = i + 2 * PI * j / petals
        val far = center + vec(cos(angle), sin(angle)) * 600
        val ray = fline { moveTo(center).lineTo(far) }
        val hit = ray.crossings2D(beds[i]).minByOrNull { it.t } ?: continue
        val end = vec(hit.point.x, hit.point.y)
        if (center.distance(end) < 3) continue
        val reach = if (big) 0.78f else 0.68f
        for (step in 0..4) {
            val tip = Vec2(center).lerp(end, reach - step * 0.1f)
            val petal = blade(center, tip, if (big) 0.19 else 0.25, 0.06)
            if (!fits(petal, beds[i])) continue
            flower += petal
            break
        }
    }
    heads[i] = flower
}
prop<List<Int>>(sunny) = large
propDown<Map<Int, FLine>>(petalLines) = heads
showPlane(heads.values.toList(), width = 540, height = 420)
```

![How long can a petal grow?](assets/floral_patterns/Bloom.svg){: style="background: #050505" }

## Draw — Put the colours back

The small flowers are scarlet. A gold one gets a dark heart sized by the
square root of its area. Try colouring just the stems red instead.

The corner walk and the leaf fit are separate decisions. A swinging vine
can still pass under a leaf. For this study each site needs a single patch
without holes. If one cell spans several parts of a thin letter, increase
the number of darts or work one letter at a time.

```diffstatic {data-lang=kotlin}
val gold = vec(1, 0.74, 0.34, 1)
val red = vec(1, 0.25, 0.19, 1)
val sage = vec(0.52, 0.78, 0.61, 1)
val blossoms = mutableListOf<FLine>()

for ((i, stem) in flowers) {
    val center = centers[i]
    val big = i in sunny
    val flower = petalLines[i]?.copy() ?: continue
    blossoms.add(
        fline {
            moveTo(stem).lineTo(center)
            color = sage
        },
    )
    blossoms.add(
        flower.apply {
            filled = true
            stroked = false
            color = if (big) gold else red
        },
    )
    if (big)
        blossoms.add(
            fline {
                circle(center.x, center.y, 0.1 * sqrt(abs(beds[i].area2D())))
                filled = true
                stroked = false
                color = vec(0.28, 0.13, 0.06, 1)
            },
        )
}
showPlane(vines + leafInk + blossoms, width = 880, height = 760)
```

![Put the colours back](assets/floral_patterns/Draw.svg){: style="background: #050505" }

## Try a palmette

Imagine cutting the O at twelve o’clock and unrolling it. Now it’s a band, narrow
at the ends and broad at the sides. In [A Handbook of Ornament](https://upload.wikimedia.org/wikipedia/commons/7/71/Handbook_of_ornament%3B_a_grammar_of_art%2C_industrial_and_architectural_designing_in_all_its_branches%2C_for_practical_as_well_as_theoretical_use_%28IA_handbookoforname1900meye%29.pdf#page=161),
Franz Sales Meyer distinguishes a stem running along the middle of a band from one
waving across its width (plates 93–94). Our broken rim lets the vines turn across
the band. Try following one long vine with your eye.

Plate 92 gives us another experiment. Replace **Fit** with this box, then run
**Bloom** and **Draw**. Five blades share a base. Their lengths fall away from
the middle of the fan. Try changing `-2..2` to `-3..3` and reducing the angle
between neighbours. The same fences now hold quite a different plant.

```diffstatic {data-lang=kotlin}
val sage = vec(0.52, 0.78, 0.61, 1)
val foliage = mutableListOf<FLine>()

prop<(FLine, FLine) -> Boolean>(fits) = { drawing, bed ->
    drawing.byDifferenceWith(bed).nodes.isEmpty() && drawing.byDifferenceWith(letter).nodes.isEmpty()
}

// After Meyer's palmette, plate 92
for ((i, axis) in leaves) {
    val (stem, corner) = axis
    val center = centers[i]
    val base = Vec2(stem).lerp(center, 0.35f)
    val tip = Vec2(corner).lerp(center, 0.4f)
    val along = tip - base
    val across = vec(-along.y, along.x)

    for (j in -2..2) {
        val angle = j * 0.28
        val direction = along * cos(angle) + across * sin(angle)
        for (k in 0..8) {
            val length = (1 - 0.14 * abs(j)) * (1 - 0.09 * k)
            val start = base + direction * 0.08
            val end = base + direction * length
            val leaf = blade(start, end, 0.10, 0.015 * j)
            if (!fits(leaf, beds[i])) continue
            foliage.add(
                leaf.apply {
                    filled = true
                    stroked = false
                    color = sage
                },
            )
            break
        }
    }
    foliage.add(
        fline {
            moveTo(stem).lineTo(base)
            color = sage
        },
    )
}

propDown<List<FLine>>(leafInk) = foliage
showPlane(vines + leafInk, width = 540, height = 420)
```

![Green palmettes with red and gold flowers](assets/floral_patterns/Palmette.svg){: style="background: #050505" }

## Vertebrate and undulate bands

Follow the green stem with your eye. In the vertebrate band it stays halfway between the edges. In the undulate band it swings from side to side, giving the flowers more room and squeezing the leaves opposite them. One number controls the difference.

Try this second study in a fresh document. [Download FloralBands](assets/floral_patterns/FloralBands.yaml)
or connect the eight boxes below in order. The two arrangements come from
[Franz Sales Meyer’s *A Handbook of Ornament*, plates 93 and 94](https://upload.wikimedia.org/wikipedia/commons/7/71/Handbook_of_ornament%3B_a_grammar_of_art%2C_industrial_and_architectural_designing_in_all_its_branches%2C_for_practical_as_well_as_theoretical_use_%28IA_handbookoforname1900meye%29.pdf#page=161).

**720 × 120 · Eight beats**

![Vertebrate floral band on 720 × 120 · Eight beats](assets/floral_patterns/Vertebrate-wide.svg){: style="background: #050505" }

![Undulate floral band on 720 × 120 · Eight beats](assets/floral_patterns/Undulate-wide.svg){: style="background: #050505" }

### Strip — Cut across a rectangle

Each cut is a pair of points on opposite edges. Swap 720 and 120 to turn the strip upright. The little inset leaves room for the ends of the stem.

```diffstatic {data-lang=kotlin}
// Two ways to grow a band, after Franz Sales Meyer, A Handbook of Ornament, plates 93 and 94.
prop<(Double, Double) -> List<Pair<Vec2, Vec2>>>(strip) = { w, h ->
    List(361) { i ->
        val inset = 2.5 / max(w, h)
        val t = inset + (1 - 2 * inset) * i / 360.0
        if (w >= h) vec(w * t, 0) to vec(w * t, h) else vec(w, h * t) to vec(0, h * t)
    }
}

val cuts = strip(720.0, 120.0).filterIndexed { i, _ -> i % 15 == 0 }
showPlane(cuts.map { (a, b) -> fline { moveTo(a).lineTo(b) } }, width = 720, height = 180)
```

### Letter — Bend the strip into an O

Send a ray through the O at every degree. Join the inner crossing to the outer one. This works for a ring where every ray crosses the outline twice. The last cut repeats the first to close the loop.

```diffstatic {data-lang=kotlin}
prop<FLine>(outline) = layoutText("O", typeface("Serif", 600, bold = true)).toFLine()
val bounds = outline.fast2DBounds()
val origin = vec(bounds.x + bounds.w / 2, bounds.y + bounds.h / 2)

prop<List<Pair<Vec2, Vec2>>>(loopCuts) =
    List(361) { i ->
        val a = 2 * PI * i / 360
        val end = origin + vec(cos(a), sin(a)) * bounds.h
        val ray = fline { moveTo(origin).lineTo(end) }
        val hits = ray.crossings2D(outline).sortedBy { it.t }
        val near = hits.first().point
        val far = hits.last().point
        vec(near.x, near.y) to vec(far.x, far.y)
    }
val spokes = loopCuts.filterIndexed { i, _ -> i % 6 == 0 }
showPlane(spokes.map { (a, b) -> fline { moveTo(a).lineTo(b) } } + outline)
```

### Ruler — Space the beats

Measure each step along the middle. Divide by the square root of the local width to put a few more beats in narrow places. Try replacing the whole division with d and watch the dots move.

```diffstatic {data-lang=kotlin}
prop<(List<Pair<Vec2, Vec2>>) -> List<Double>>(ruler) = { cuts ->
    val middle = cuts.map { (a, b) -> (a + b) * 0.5 }
    val distances = middle.zipWithNext { a, b -> a.distance(b).toDouble() }
    val widths = cuts.map { (a, b) -> a.distance(b).toDouble() }
    val steps = distances.mapIndexed { i, d -> d / sqrt((widths[i] + widths[i + 1]) * 0.5) }
    steps.runningFold(0.0) { total, step -> total + step }
}

prop<(List<Pair<Vec2, Vec2>>, List<Double>, Double, Double) -> Vec2>(across) = { cuts, marks, t, u ->
    val distance = t.coerceIn(0.0, 1.0) * marks.last()
    val i = marks.indexOfFirst { it >= distance }.coerceAtLeast(1)
    val f = (distance - marks[i - 1]) / (marks[i] - marks[i - 1])
    val (a, b) = cuts[i - 1]
    val (c, d) = cuts[i]
    Vec2(a).lerp(c, f.toFloat()).lerp(Vec2(b).lerp(d, f.toFloat()), u.toFloat())
}

val marks = ruler(loopCuts)
val dots = List(48) { i -> across(loopCuts, marks, i / 48.0, 0.5) }
showPlane([outline, pointCloudFLine(dots)])
```

### Stem — Give the stem a swing

At zero the stem follows the middle. At 0.26 it moves just over a quarter of the width each way. Try 0.12 here, then use it in Compare.

```diffstatic {data-lang=kotlin}
prop<(Double, Double) -> Double>(spine) = { beat, swing ->
    0.5 + swing * sin(PI * beat)
}

val samples = strip(720.0, 120.0)
val marks = ruler(samples)
val swings: List<Double> = [0.0, 0.26]
val lines = swings.map { swing ->
    val path =
        List(361) { i ->
            val t = i / 360.0
            across(samples, marks, t, spine(8 * t, swing))
        }
    polylineFrom(path).apply {
        thickness = 2.5
        color = if (swing == 0.0) vec(1, 0.74, 0.34, 1) else vec(0.52, 0.78, 0.61, 1)
    }
}
showPlane(lines, width = 720, height = 160)
```

### Leaf — Bend a blade

Draw two curves from the same base to the same tip. Subtract a much thinner blade to open a vein. Change the sign of bend to turn the leaf the other way.

```diffstatic {data-lang=kotlin}
prop<Vector4f>(leafGreen) = vec(0.52, 0.78, 0.61, 1)
prop<(Vec2, Vec2, Double, Double) -> FLine>(leaf) = { base, tip, width, bend ->
    val d = tip - base
    val n = vec(-d.y, d.x)
    fun p(x: Double, y: Double) = vec(base + d * x + n * y, 0)
    fun blade(w: Double) = fline {
        moveTo(base)
        cubicTo(p(0.24, bend + w), p(0.68, bend + w), vec(tip, 0))
        cubicTo(p(0.68, bend - w), p(0.24, bend - w), vec(base, 0))
        close()
    }
    blade(width).byDifferenceWith(blade(width * 0.10)).apply {
        filled = true
        stroked = false
        color = leafGreen
    }
}
val pair: List<FLine> =
    [leaf(vec(0.5, 0), vec(0.06, 0.89), 0.15, 0.18), leaf(vec(0.5, 0), vec(0.94, 0.89), 0.15, -0.18)]
showPlane(pair, width = 400, height = 260)
```

### Rosette — Change the rhythm

Give every third flower five red petals. The others get ten gold ones. Change the 3 to a 2 and see which side gets all the red flowers.

```diffstatic {data-lang=kotlin}
val gold = vec(1, 0.74, 0.34, 1)
val red = vec(1, 0.25, 0.19, 1)

prop<(Int) -> List<FLine>>(sprig) = { i ->
    val petals = if (i % 3 == 1) 5 else 10
    val flower = fline {
        repeat(petals) { j ->
            val a = 2 * PI * j / petals + 0.2
            fun p(r: Double, t: Double) = vec(0.5 + r * cos(a + t), 0.61 + 1.35 * r * sin(a + t), 0)
            moveTo(0.5, 0.61)
            cubicTo(p(0.33, -2.9 / petals), p(0.33, 2.9 / petals), p(0.0, 0.0))
            close()
        }
        filled = true
        stroked = false
        color = if (petals == 5) red else gold
    }
    val stalk = fline {
        moveTo(0.5, 0).lineTo(0.5, 0.61)
        color = leafGreen
        thickness = 1.7
    }
    val heart = fline {
        circle(0.5, 0.61, 0.055)
        filled = true
        stroked = false
        color = vec(0.28, 0.13, 0.06, 1)
    }
    val left = leaf(vec(0.5, 0), vec(0.06, 0.89), 0.15, 0.18)
    val right = leaf(vec(0.5, 0), vec(0.94, 0.89), 0.15, -0.18)
    val result: List<FLine> = [stalk, left, right, flower, heart]
    result
}
showPlane(sprig(0), width = 400, height = 280)
```

### Plant — Share the space

Place a sprig on one side and a long leaf on the other. Measure each from the stem to its own edge. As the stem swings, both motifs change shape with it.

```diffstatic {data-lang=kotlin}
prop<(List<Pair<Vec2, Vec2>>, Int, Double) -> List<FLine>>(plant) = { cuts, beats, swing ->
    val marks = ruler(cuts)
    fun at(t: Double, side: Double): Vec2 {
        val y = spine(t * beats, swing)
        val room = if (side < 0) y else 1 - y
        return across(cuts, marks, t, y + side * room)
    }

    val stem = polylineFrom(List(721) { i -> at(i / 720.0, 0.0) }).apply {
        color = leafGreen
        thickness = 3.2
    }

    val drawing = mutableListOf(stem)
    val longLeaf = leaf(vec(0.04, 0), vec(0.96, 0.85), 0.18, 0.20)
    repeat(beats) { i ->
        val side = if (i % 2 == 0) -1.0 else 1.0
        fun place(line: FLine, direction: Double) =
            line
                .bySubdividing(2)
                .transform { p ->
                    vec(at((i + p.x.toDouble()) / beats, direction * p.y), 0)
                }
                .apply {
                    color = line.color
                    filled = line.filled
                    stroked = line.stroked
                    thickness = line.thickness
                }
        for (part in sprig(i)) drawing.add(place(part, side))
        drawing.add(place(longLeaf, -side))
    }
    drawing
}
showPlane(plant(strip(720.0, 120.0), 8, 0.26), width = 800, height = 200)
```

### Compare — Try the same drawing on three shapes

Read each pair from top to bottom, vertebrate then undulate. For the O, try 18, 24 or 30 beats. Multiples of six let the alternating sides and the three-flower colour cycle meet at the seam.

```diffstatic {data-lang=kotlin}
val wide = strip(720.0, 120.0)
val deep = strip(600.0, 210.0)

fun compare(name: String, swing: Double) {
    showPlane(plant(wide, 8, swing), channel = "$name-wide", width = 840, height = 180)
    showPlane(plant(deep, 4, swing), channel = "$name-deep", width = 840, height = 320)
    showPlane(plant(loopCuts, 24, swing), channel = "$name-O", width = 720, height = 640)
}

compare("Vertebrate", 0.0)
compare("Undulate", 0.26)
```

**600 × 210 · Four beats**

![Vertebrate floral band on 600 × 210 · Four beats](assets/floral_patterns/Vertebrate-deep.svg){: style="background: #050505" }

![Undulate floral band on 600 × 210 · Four beats](assets/floral_patterns/Undulate-deep.svg){: style="background: #050505" }

**Serif O · Twenty-four beats**

![Vertebrate floral band on Serif O · Twenty-four beats](assets/floral_patterns/Vertebrate-O.svg){: style="background: #050505" }

![Undulate floral band on Serif O · Twenty-four beats](assets/floral_patterns/Undulate-O.svg){: style="background: #050505" }
