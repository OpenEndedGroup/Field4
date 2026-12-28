# Optimal Transport

Optimal transport asks how to move one set of points onto another at the least total cost: which
source goes to which target, or how much of each source goes to each target. Field has five
solvers for it, all in `afield.geometry.spatial`, and they answer slightly different questions:

| | answers | sizes | cost |
| --- | --- | --- | --- |
| `assignment` | which target each source goes to, exactly | two sets of the same size | `O(n³)`: hundreds to a few thousand points |
| `matchPoints` | the same, approximately | the same size, 2D or 3D | `O(n log n)`: a million points a side |
| `matchPointsExact` | the same, exactly, with a certificate | the same size, 2D or 3D | under a second at 10,000 points, 13 s at 100,000, 10 minutes at a million |
| `sinkhorn` | how much of each source goes to each target | any sizes, any weights | `O(n·m)` per iteration |
| [`transportDensity`](#reshaping-one-picture-into-another) | where each part of one picture's light goes in another | two pictures | about a second at 256 × 256 |

All of them use squared distance as the cost when they are given points, which is the cost that makes
the answer move things in straight lines without crossings.

## Matching two sets one to one

`assignment` is the Hungarian method: give it two lists of points of the same length, and
`result[i]` is the index of the point `from[i]` should go to. Nothing is left over and nothing is
used twice, and no other pairing has a smaller total squared distance. [`matchPoints`](agent_transcripts.md#point_matching)
gives up that guarantee to reach clouds a thousand times larger. Here both match 300 points in a
square onto 300 on a circle around it:

```diffstatic_runner {data-lang=kotlin screenshot="assets/optimal_transport/matching.png" capture="box" open-outputs="true" wait-output="true" embed="true" padding="12" name="optimal-transport-matching" alt="two sunbursts of coloured chords, each joining a point inside a square to a point on the circle around it, coloured by the angle of the circle point. The exact matching on the left has no crossing chords; the BSP-OT matching on the right has a few chords that cross their neighbours"}
// 300 points in a square matched onto 300 on a circle around it: exactly, by the Hungarian method,
// and approximately, by BSP-OT
val rnd = java.util.Random(2)
val square = List(300) { vec(rnd.nextDouble() * 260 - 130, rnd.nextDouble() * 260 - 130) }
val circle = List(300) {
    val a = 2 * PI * it / 300
    vec(220 * cos(a), 220 * sin(a))
}

val exact = assignment(square, circle).map { circle[it] }
val approx = matchPoints(square, circle).reorder(circle)

fun meanTravel(partner: List<Vec2>) =
    square.indices.sumOf { square[it].distanceSquared(partner[it]).toDouble() } / square.size
println("mean squared travel, exact: ${meanTravel(exact).f0}")
println("mean squared travel, BSP-OT: ${meanTravel(approx).f0}")

fun chord(from: Vec2, to: Vec2, dx: Double) = FLine().moveTo(from.x + dx, from.y).lineTo(to.x + dx, to.y).also {
    it.thickness = 0.8
    it.color = okhsl(atan2(to.y.toDouble(), to.x.toDouble()) * 180 / PI + 360, 0.85, 0.65, 0.8)
}
lines(
    square.indices.map { chord(square[it], exact[it], -250.0) } +
        square.indices.map { chord(square[it], approx[it], 250.0) },
    w = 1000.0,
    h = 500.0,
    fitToSize = true,
)
displayOpen("lines")
```

The exact matching's mean squared travel is the smallest possible, 15948 here, and BSP-OT's is
16083, under one percent above it; the crossing chords on the right are where the difference is.

`assignment(cost)` takes a cost matrix instead of points, for any cost you can compute: `cost[i][j]` is the price of sending
source `i` to target `j`, and the matrix must be square.

## Matching in 3D

Give `matchPoints` two lists of `Vec3` and it matches in space. It takes the 2D matcher's answer
on the XY, XZ and YZ views of the clouds, then on six oblique views, and from each view keeps only
the swaps that shorten the real 3D travel. `projections` sets how many views it tries; nine is the
default. Here 400 points on a coiled ribbon are matched onto 400 on a sphere. Each source is drawn
three times, at its start, halfway to its partner, and at the partner itself:

```diffstatic_runner {data-lang=kotlin screenshot="assets/optimal_transport/matching_3d.png" capture="box" open-outputs="true" wait="2.0" embed="true" padding="12" name="optimal-transport-matching-3d" alt="seen down the Z axis, a ring of coloured chords running outward from a coiled ribbon to the sphere around it, each colour confined to its own sector of the ring, with small white dots at both ends and halfway along each chord"}
// 400 points on a coiled ribbon matched onto 400 on a sphere, then a halfway frame of the morph
val rnd = java.util.Random(3)
val ribbon = List(400) {
    val t = it / 400.0 * PI * 6
    vec(cos(t) * 90.0, sin(t) * 90.0, (it / 400.0 - 0.5) * 260.0 + rnd.nextDouble() * 20)
}
val sphere = List(400) {
    // even spacing on the sphere by the golden angle
    val z = 1 - 2 * (it + 0.5) / 400
    val a = it * 2.399963
    val r = sqrt(1 - z * z)
    vec(cos(a) * r * 170.0, sin(a) * r * 170.0, z * 170.0)
}

val match = matchPoints(ribbon, sphere)
val partner = match.reorder(sphere)
println("mean squared travel before: ${(match.costHistory.first() / 400).f0}, after: ${(match.squaredCost / 400).f0}")

fun hue(p: Vec3) = okhsl(atan2(p.y.toDouble(), p.x.toDouble()) * 180 / PI + 360, 0.85, 0.65, 0.9)

val chords = ribbon.indices.map {
    FLine().moveTo(ribbon[it]).lineTo(partner[it]).also { line ->
        line.color = hue(partner[it])
        line.thickness = 1.0
    }
}
fun dots(points: List<Vec3>, size: Double) = fline {
    points.forEach { moveTo(it) }
    pointed = true
    pointSize = size
    stroked = false
    color = vec(1.0, 1.0, 1.0, 0.8)
}
val halfway = ribbon.indices.map { ribbon[it] + (partner[it] - ribbon[it]) * 0.5 }
val clouds: List<FLine> = [dots(ribbon, 0.25), dots(sphere, 0.25), dots(halfway, 0.4)]

threeLines(
    chords + clouds,
    channel = "matching-3d",
    height = 500,
    editable = false,
)
```

Pairing each ribbon point with the sphere point of the same index gives a mean squared travel of
57,546. Matching brings it down to 5,563. The chords run outward from the ribbon, and each colour
(the angle of the sphere point around Z) stays in its own sector. `match.costHistory` holds the total
squared travel before the first view and after each one, so you can see how much each extra view
still buys.

To morph, interpolate each source toward `partner[i]`, as the halfway frame does; because the
pairing is one to one, every particle arrives at a different point of the new shape.
`BspOt3D.match(fromXyz, toXyz)` takes the same clouds as packed `FloatArray` triples, the layout
of a particle buffer, and returns the same `targetOfSource` permutation.

## Exact matching for large clouds

`matchPointsExact` starts with the `matchPoints` pairing and improves it to within a specified
tolerance of the optimum, for clouds far too big for `assignment`. Alongside the pairing it returns
`result.dualBound`, a lower bound on what *any* pairing could cost. Subtract that from the cost of
the returned pairing and you get `result.gap`, a bound on how much better the optimal pairing could be.
By default the solver aims for a gap of less than a billionth of the cost (`tolerance`).

Being exact matters most when the points move. Here a lit sphere and a five-petalled flower are each
stippled into 6000 dots with [`stipple`](stipple_transport.md), and every dot flies to its partner.
Each dot is coloured by where it starts. The frames run left to right at t = 0, 0.2, 0.4, 0.6, 0.8 and
1; the top row flies by the exact matching, the bottom row by BSP-OT:

```diffstatic_runner {data-lang=kotlin screenshot="assets/optimal_transport/exact_morph.png" capture="box" open-outputs="true" wait-output="true" embed="true" padding="12" name="optimal-transport-exact-morph" alt="two rows of six frames of coloured dots, each turning a stippled sphere into a stippled five-petalled flower. In the top row, matched exactly, every frame is evenly spaced with colours in clean sectors. In the bottom row, matched by BSP-OT, the middle frames are clumped and torn in places, with flecks of the wrong colour; the first and last frames of both rows are the same. Under them a line falls steadily from about minus 1.5 to minus 9: the logarithm of the relative gap after each phase of the repair"}
// A lit sphere and a five-petalled flower, each stippled into 6000 dots, then flown from one to the
// other: on the top row by the exact matching, on the bottom row by BSP-OT.
val size = 360
fun picture(tone: (Double, Double) -> Double) =
    Img.generate(size, size) { x, y -> tone(x / (size / 2.0) - 1, y / (size / 2.0) - 1).toFloat() }

val sphere = picture { x, y ->
    val r2 = (x * x + y * y) / 0.8
    if (r2 < 1) 0.05 + 0.95 * max(0.0, -0.5 * x - 0.6 * y + 0.6 * sqrt(1 - r2)) else 1.0
}
val flower = picture { x, y ->
    val r = sqrt(x * x + y * y)
    val edge = 0.5 + 0.38 * cos(5 * atan2(y, x))
    if (r < edge) 0.1 + 0.8 * r / edge else 1.0
}
val from = sphere.stipple(6000, iterations = 12, invert = true)
val to = flower.stipple(6000, iterations = 12, invert = true)

val exact = matchPointsExact(from, to)
val bsp = matchPoints(from, to)
println("BSP-OT: ${(bsp.squaredCost / 6000).f2} mean squared travel")
println(
    "exact:  ${exact.meanSquaredDistance.f2}, at most ${exact.gap.f6} above the best possible, in ${exact.millis.f0} ms",
)

// Each dot is coloured by where it starts, by angle around the sphere's centre, so a dot that
// crosses its neighbours' paths shows up as a fleck of the wrong colour.
fun hue(p: Vec2) = okhsl(atan2(p.y - size / 2.0, p.x - size / 2.0) * 180 / PI + 360, 0.9, 0.68)
val times = [0.0, 0.2, 0.4, 0.6, 0.8, 1.0]
val width = times.size * size
val pixels = IntArray(width * 2 * size) { 0xff14161c.toInt() }
fun draw(partner: IntArray, left: Int, top: Int, t: Double) {
    for (i in from.indices) {
        val a = from[i]
        val b = to[partner[i]]
        val x = (a.x + (b.x - a.x) * t).toInt()
        val y = (a.y + (b.y - a.y) * t).toInt()
        val c = hue(a)
        val argb =
            (0xff shl 24) or
                ((c.x * 255).toInt().coerceIn(0, 255) shl 16) or
                ((c.y * 255).toInt().coerceIn(0, 255) shl 8) or
                (c.z * 255).toInt().coerceIn(0, 255)
        for (dy in 0..2) for (dx in 0..2) {
            val px = x + dx
            val py = y + dy
            if (px in 0 until size && py in 0 until size) pixels[(top + py) * width + left + px] = argb
        }
    }
}
// the morph left to right, exact matching on the top row, BSP-OT on the bottom
times.forEachIndexed { k, t ->
    draw(exact.targetOfSource, k * size, 0, t)
    draw(bsp.targetOfSource, k * size, size, t)
}
showImage(pixels, width, 2 * size, channel = "morph")

// The certificate as the repair goes: the most each phase's assignment can exceed the optimum,
// relative to its cost. Phase 0 is the BSP-OT start, measured against the final dual bound.
val gaps = listOf((exact.startCost - exact.dualBound) / exact.dualBound) + exact.phases.map { it.gap / it.primal }
showSignals(
    "log₁₀ relative gap" to gaps.map { log10(max(it, 1e-16)) },
    x = gaps.indices.toList(),
    channel = "gap",
    xTitle = "ε phase (0 is the BSP-OT start)",
    height = 220,
)
```

Both rows start and end on the same two stipples. Look at the middle frames, where the exact
matching keeps the dots more evenly spaced. BSP-OT’s pairing costs 3.8% more, and the dots
cross, clump and leave holes in its middle frames. The plot under the pictures shows how the gap
shrinks as the solver improves the pairing. Phase 0 is the BSP-OT pairing, measured against
the final bound; each later phase shrinks the gap by about a factor of six, and the last leaves it at
about a billionth of the cost. The run prints the gap in squared pixels.

The repair works on the dual of the matching problem: a price on every target. Prices that are
consistent with every possible pair prove a lower bound on every pairing, and a pairing in which each
source takes its cheapest target at those prices is optimal. `matchPointsExact` starts with prices
read off the BSP-OT pairing, lets sources bid for a handful of targets near their BSP-OT partner,
and checks each round against *all* targets with a k-d tree, adding any target the handful missed.
Measured on two clouds of uniform random points, one shifted by a quarter of its width, on an
Apple-silicon laptop that was busy with other builds:

| points | BSP-OT, mean squared travel above the optimum | certified relative gap | time |
| --- | --- | --- | --- |
| 10,000 | 0.15% | 9 × 10⁻¹⁰ | 0.6 s |
| 100,000 | 0.024% | 8 × 10⁻¹⁰ | 13 s |
| 1,000,000 | 0.0038% | 6 × 10⁻¹⁰ | 9.5 minutes |

The jvmTest `ExactOtTest` checks it against `assignment` on random clouds of up to 600 points and
prints the first two rows from its own run; the million-point row is from a separate run of the
same code. Give it two lists of `Vec3` and it matches in space, starting
from the 3D `matchPoints`. `result.sourcePotential` and `result.targetPotential` are the certificate
itself, if you want to check it: `u[i] + v[j]` never exceeds the squared distance from source `i` to
target `j`. Open [optimal_transport_exact](offline.html?file=assets/optimal_transport_exact/metadata.edn)
to see the dots fly back and forth, alongside the six frames above.

??? aside "Where the method comes from"
    The approach, an approximate bijection repaired over a sparse candidate graph with dual
    information, follows the description in Genest and Coeurjolly’s [Scalable Exact Optimal Transport
    Assignments](https://arxiv.org/abs/2612.22399) (2026). The timings above come from running
    Field’s implementation.
    The details (warm prices integrated from the BSP-OT displacements, an ε-scaling auction, a
    pricing query with the prices' linear slope taken out) are in [the implementation notes](https://github.com/OpenEndedGroup/Field4/blob/main/dev_docs/EXACT_OT.md).

## Morphing between two surfaces

For a one-to-one morph between two surfaces we need two clouds with the same number of points,
each nicely spaced over its surface. `SurfacePoints` spreads points over the zero set of a distance
field, inserting and merging them as needed to reach the requested `spacing`. Relax the first shape
freely, then use its count as `initialCount` on the second shape and set `adaptEvery = 0` to keep
that count fixed. Here we turn a torus into a rounded SolidSL cube, scaling the cube’s spacing
from its area so that the same number of points can fit evenly over it.

```diffstatic_runner {data-lang=kotlin screenshot="assets/optimal_transport/surface_morph.png" capture="box" open-outputs="true" wait="2.0" embed="true" padding="12" name="optimal-transport-surface-morph" alt="three clouds of evenly spaced dots in a row, seen from above at an angle and coloured in sectors by angle: a torus on the left, a rounded cube on the right, and between them the halfway frame, a lumpy ring that is part torus and part cube, with each colour still in its own sector"}
import afield.lang.solidsl.*

// A torus relaxed freely: the count is what a spacing of 0.07 needs
val window = boundsAround(radius = 1.3)
val torus = SurfacePoints(sdfTorus(0.8, 0.3), window, spacing = { 0.07 }).relax(150)

// The same count on a rounded cube, at the spacing that spreads it evenly there
val cube = smoothUnion(cuboid(1.1, 1.1, 1.1), sphere(0.72), 0.15).toScalarField()
val cubeEstimate = SurfacePoints(cube, window, spacing = { 0.07 }).predictedCount
val h = 0.07 * sqrt(cubeEstimate.toDouble() / torus.count)
val onCube = SurfacePoints(cube, window, spacing = { h }, initialCount = torus.count, adaptEvery = 0).relax(150)

val from = torus.positions()
val to = onCube.positions()
val n = min(from.size, to.size)
val match = matchPointsExact(from.take(n), to.take(n))
println("${torus.count} points on the torus, ${onCube.count} on the cube; certified gap ${match.relativeGap}")

// Three frames side by side, every dot coloured by where it started around the torus
fun frame(t: Double, shift: Double): List<FLine> =
    (0 until 12).map { sector ->
        fline {
            for (i in 0 until n) {
                val a = from[i]
                if (((atan2(a.y.toDouble(), a.x.toDouble()) / PI + 1) * 6).toInt() % 12 != sector) continue
                val b = to[match.targetOfSource[i]]
                moveTo(vec(shift + a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t))
            }
            pointed = true
            pointSize = 0.9
            stroked = false
            color = okhsl(sector * 30.0, 0.85, 0.65, 1.0)
        }
    }
three(name = "surface-morph", height = 340) {
    lines(frame(0.0, -2.7) + frame(0.5, 0.0) + frame(1.0, 2.7))
    camera(yaw = 0.0, pitch = 40.0, distance = 5.2)
    background("#06080a")
    helpers(false)
}
```

Look at the middle frame. Every dot is on its way to a different point of the cube, and the
colours stay in their sectors. The matching minimizes the dots’ total squared travel distance,
up to the solver’s certified tolerance. `PlanePoints` spreads points in a rectangle, and
`stippleAdaptive` uses it to stipple an image with as many dots as its tones need. Use `stipple(count)` if you have a
particular number in mind. Open [one_point_relaxation](agent_transcripts.md#one_point_relaxation)
to watch the morph run.

## Moving mass: Sinkhorn

`sinkhorn` relaxes both of the one-to-one rules. The two sets can be different sizes, each point can
carry a weight, and a source can split between several targets. What comes back is a
`TransportPlan`: `plan.plan[i][j]` is how much of source `i` goes to target `j`, every row adds up to
that source's weight and every column to that target's, and the total cost `plan.cost` is as small
as it can be subject to one more term, the entropy of the plan, scaled by `epsilon`. That term is
what makes the problem fast and smooth to solve, and it is also a dial: a large `epsilon` blurs each
source over many targets, and a small one makes the plan nearly a one-to-one matching.

`epsilon` is in the units of the cost, and with squared distances that is an area: its square root
is roughly how far the blur reaches. Here 40 weighted points in a blob send their mass to 25 on a
ring, at `epsilon = 5000` on the left and `50` on the right; each line's brightness is how much
moves along it, and each blob point's size is its weight:

```diffstatic_runner {data-lang=kotlin screenshot="assets/optimal_transport/sinkhorn.png" capture="box" open-outputs="true" wait-output="true" embed="true" padding="12" name="optimal-transport-sinkhorn" alt="two copies of the same picture, a cloud of white dots of varying size on the left joined by amber lines to a ring of dots on the right. In the left copy every dot sends faint lines to many ring points, a dense fan. In the right copy most dots send one or two bright lines, and the larger dots at the top of the cloud send theirs to the upper part of the ring"}
// 40 points in a blob, weighted toward its top, and 25 evenly spaced on a ring beside it.
// Sinkhorn moves the mass of one onto the other; a line's brightness is how much moves along it.
val rnd = java.util.Random(5)
val blob = List(40) { vec(rnd.nextGaussian() * 25 - 110, rnd.nextGaussian() * 40) }
val ring = List(25) {
    val a = 2 * PI * it / 25
    vec(90 + 60 * cos(a), 60 * sin(a))
}
// the drawing's y runs down, so this makes the top of the blob heavier
val weights = DoubleArray(blob.size) { (1.0 - blob[it].y / 40.0).coerceAtLeast(0.1) }

fun dot(p: Vec2, dx: Double, r: Double) = FLine().circle(p.x + dx, p.y, r).also {
    it.filled = true
    it.stroked = false
    it.color = vec(0.8, 0.85, 0.95, 1.0)
}

fun panel(epsilon: Double, dx: Double): List<FLine> {
    val plan = sinkhorn(blob, ring, epsilon, sourceWeights = weights)
    println("ε = " + epsilon + ": " + plan)
    val most = plan.plan.maxOf { it.max() }
    val moves =
        blob.indices.flatMap { i ->
            ring.indices
                .filter { j -> plan.plan[i][j] > most * 0.02 }
                .map { j ->
                    FLine().moveTo(blob[i].x + dx, blob[i].y).lineTo(ring[j].x + dx, ring[j].y).also {
                        it.thickness = 1.2
                        it.color = vec(0.95, 0.72, 0.25, plan.plan[i][j] / most)
                    }
                }
        }
    return moves +
        blob.indices.map { dot(blob[it], dx, 1.5 + 2.5 * weights[it] / weights.max()) } +
        ring.map { dot(it, dx, 2.5) }
}

// ε is an area in the points' units: 5000 blurs over about √5000 ≈ 70, 50 over about 7
lines(panel(5000.0, -230.0) + panel(50.0, 230.0), w = 1000.0, h = 360.0, fitToSize = true)
displayOpen("lines")
```

The plan's `toString` reports its cost, how many iterations it took and how far its marginals are
from the weights. Smaller `epsilon` takes more iterations: here 20 at `5000` and 5200 at `50`.
As `epsilon` shrinks, the cost approaches the exact `assignment` cost. For equal sizes and
weights, `strongest()` shows the target receiving the most mass from each source; inspect the full
plan when you need a one-to-one assignment.

Two things to do with a plan:

- `plan.barycentricMap(to)` gives each source the weighted mean of the targets it sends mass to:
  where it goes, on average. With a small `epsilon` that is close to its single partner, so it is a
  way to move points that copes with the sets being different sizes.
- `plan.f` and `plan.g` are the dual potentials. The plan is \( \exp\bigl((f_i + g_j - \mathrm{cost}_{ij}) / \varepsilon\bigr) \),
  so they are a compact description of it, and `sinkhorn(..., initialF = f, initialG = g)` starts a
  new solve from them.

For a few thousand points or more, `multiscaleSinkhorn` solves a coarse version of the problem first,
on centres chosen by farthest-point sampling, and starts each finer level from the potentials of the
one before. The finest level is the full problem, so it reaches the plan `sinkhorn` would; it just
takes fewer sweeps over the full-size cost matrix to get there.

## Reshaping one picture into another

The solvers above move points. [`transportDensity`](reference/graphics.md#density-transport-kt--transportdensity) moves brightness: it treats a picture as light spread over a
rectangle, and finds how to push that light about, without tearing or overlapping, until it makes a second picture. The result is a smooth map
from one rectangle to the other. [`morph(t)`](reference/graphics.md#density-transport-kt--densitytransport--morph) stops it part-way:

```diffstatic_runner {data-lang=kotlin video="assets/optimal_transport/picture_morph.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="9" fps="20" timeout="300" embed=true name="optimal-transport-picture-morph" alt="Vermeer's Girl with a Pearl Earring flows into a portrait of Abraham Lincoln and back. Edges slide from one face towards the other, and half-way there the two show through each other"}
import afield.media.image.*

fun face(name: String) = imgFromFile("public/docs/assets/holder_dither/$name.jpg").toLinear().resize(256, 300)

val map = transportDensity(to = face("lincoln"), from = face("vermeer_face"))
println(map)

loop {
    val t = 0.5 - 0.6 * cos(AnimationClock.nowSeconds() * 0.7)
    showImg((map.morph(t.coerceIn(0.0, 1.0)) * 0.35f).clamp().toSrgb(), maxSide = 560)
}
```

Nothing fades: every bit of light travels in a straight line from where it was to where it is needed. These two pictures are bright in
much the same places, so most of it has only a short way to go. Leave `from` out and the
light starts out even, which makes the map easy to see. [`net()`](reference/graphics.md#density-transport-kt--densitytransport--net) lays a regular net over the even light and carries it along. Every
cell of it still holds the same amount of light, so the net crowds together where the picture is bright:

```diffstatic_runner {data-lang=kotlin screenshot="assets/optimal_transport/picture_net.png" capture="box" open-outputs="true" wait-output="true" embed="true" padding="12" name="optimal-transport-picture-net" alt="A net of fine lines pulled into the shape of a face: tight and bright over the cheek, collar and turban, wide open over the dark background"}
import afield.media.image.*

val picture = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").toLinear().resize(384, 452)
val map = transportDensity(to = picture)
val net = map.net(60, 70)
net.forEach {
    it.thickness = 1.4
    it.color = Vec4(1f, 0.93f, 0.8f, 1f)
}
lines(net, w = 700.0, h = 824.0, fitToSize = true)
displayOpen("lines")
```

[`toSource(x, y)`](reference/graphics.md#density-transport-kt--densitytransport--tosource) and [`toTarget(x, y)`](reference/graphics.md#density-transport-kt--densitytransport--totarget) give the map at a point, in either direction. `floor` adds a little even light to both
pictures, because a map cannot be smooth across a completely black area. If a picture has very hard edges and the solver says it
found no fold-free map, raise it.

The best use of it so far is [glass that throws a picture](glass_pictures.md), where the map says which part of a pane should light
which part of a wall.

### Drawing with the map

The map is a [plane map](fline_examples.md#bending-a-line-through), so it carries any drawing you give it, not only a net. Rule a page
with evenly spaced lines and send them `through` it, and they crowd together where the picture is bright. On the left is what
you get. It is a face, but a faint one:

```diffstatic_runner {data-lang=kotlin screenshot="assets/optimal_transport/drawing_rows.png" capture="box" open-outputs="true" wait="3.0" timeout="300" embed="true" padding="12" name="optimal-transport-drawing-rows" alt="Two panels of cream lines on black. On the left lines of one width bend around a face like contour lines on a map, and the face is hard to make out. On the right the same lines swell and thin, and Vermeer's Girl with a Pearl Earring stands out clearly, her cheek, collar and pearl bright against a dark background" scale="2"}
import afield.media.image.*

val girl =
    transportDensity(imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").toLinear().resize(384, 452))
val rows =
    (0 until 130).map { k ->
        fline {
            moveTo(0, (k + 0.5) * 452 / 130)
            lineTo(384, (k + 0.5) * 452 / 130)
        }
    }

val plain = rows.through(girl, tolerance = 0.15)
val inked = rows.inkThrough(girl, width = 0.66, tolerance = 0.15)
for (line in plain + inked) line.color = vec(1.0, 0.94, 0.84, 1.0)
for (line in plain) line.thickness = 0.8

showPlaneGrid(
    "through(girl)" to plain,
    "inkThrough(girl, width = 0.66)" to inked,
    columns = 2,
    cellWidth = 420,
    cellHeight = 494,
    window = Rect(0.0, 0.0, 384.0, 452.0),
    padding = 0.0,
)
```

The strips *between* the lines all hold the same light, but a line drawn at one width does not. Where the map stretches the paper it stretches the
lines as well, and longer lines put more light in the places that should have least. [`inkThrough`](reference/graphics.md#planemap-kt--inkthrough) gives every bit of a line the
ink it started with. Where the line gets longer it gets thinner, and where it is squeezed up it gets fatter. The ink then lands exactly
where the picture has light, as on the right.

It works for anything drawn with a pen. This is a page of writing, set solid in one size, in an
alphabet where each letter is a few strokes:

```diffstatic_runner {data-lang=kotlin screenshot="assets/optimal_transport/drawing_words.png" capture="box" open-outputs="true" wait="3.0" timeout="300" embed="true" padding="12" name="optimal-transport-drawing-words" alt="Vermeer's Girl with a Pearl Earring made entirely of capital letters, cream on black. The words SHE TURNS AND LOOKS AT YOU AND THE LIGHT IS ON HER CHEEK run across the page, small and heavy on her cheek, turban and collar, and huge and thin in the dark around her" scale="2"}
import afield.ai.learning.pen.HersheyFont
import afield.media.image.*

val girl =
    transportDensity(imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").toLinear().resize(384, 452))

// A page set solid in an engraver's alphabet, where every letter is a few strokes of a pen.
val font = HersheyFont.load("futural")
val words = "SHE TURNS AND LOOKS AT YOU AND THE LIGHT IS ON HER CHEEK "
val size = 6.0
val lines =
    (0 until 76).map { k ->
        val from = (k * 17) % words.length
        font.text(words.repeat(4).substring(from, from + 120), size = size, at = vec(1, 5 + k * 6, 0))
    }

val drawn = lines.inkThrough(girl, width = 0.62, tolerance = 0.1)
for (line in drawn) line.color = vec(1.0, 0.94, 0.84, 1.0)
val sheet = fline {
    rect(0.0, 0.0, 384.0, 452.0)
    filled = true
    stroked = false
    color = vec(0.04, 0.04, 0.06, 1.0)
}
showPlane([sheet] + drawn, window = Rect(0.0, 0.0, 384.0, 452.0), width = 760, height = 895, padding = 0.0)
```

Ordinary filled letters would not do. A filled shape shrinks along with the paper round it, so it covers the same share of the page
everywhere, and there is no picture.

For dark ink on light paper, ask for the picture with its light turned round, so that the ink gathers in the shadows. Here it is one line,
a spiral. `inverse` finds the place that will land on the tip of the nose, and the spiral starts there:

```diffstatic_runner {data-lang=kotlin screenshot="assets/optimal_transport/drawing_spiral.png" capture="box" open-outputs="true" wait="3.0" timeout="300" embed="true" padding="12" name="optimal-transport-drawing-spiral" alt="Abraham Lincoln drawn as one black spiral on cream paper, starting at his nose. The line is thick and close in his hair, beard and coat and thin and far apart on his forehead and collar" scale="2"}
import afield.media.image.*

// Dark ink on light paper has to crowd where the picture is dark, so turn the picture's light round.
val photo = imgFromFile("public/docs/assets/holder_dither/lincoln.jpg").toLinear().luma().resize(384, 518)
val lincoln = transportDensity(photo.map { 1 - it })

// one line from the middle to beyond the corners
val gap = 3.0
val start = lincoln.inverse(vec(174, 282))!! // the place that will land on the tip of his nose
val spiral = fline {
    val step = PI / 4
    val z = { a: Double -> Complexd(start.x, start.y) + Complexd(0.0, a).exp() * (gap * a / (2 * PI)) }
    val slope = { a: Double -> Complexd(0.0, a).exp() * Complexd(1.0, a) * (gap / (2 * PI)) }
    moveTo(start.x, start.y)
    for (k in 0 until 1200) {
        val a = z(k * step) + slope(k * step) * (step / 3)
        val b = z((k + 1) * step) - slope((k + 1) * step) * (step / 3)
        val c = z((k + 1) * step)
        cubicTo(a.re, a.im, b.re, b.im, c.re, c.im)
    }
}

val drawn = spiral.inkThrough(lincoln, width = 1.4, tolerance = 0.15)
drawn.color = vec(0.08, 0.07, 0.1, 1.0)
val sheet = fline {
    rect(0.0, 0.0, 384.0, 518.0)
    filled = true
    stroked = false
    color = vec(0.96, 0.94, 0.9, 1.0)
}
showPlane([sheet, drawn], window = Rect(0.0, 0.0, 384.0, 518.0), width = 760, height = 1026, padding = 0.0)
```

Being a plane map, it also joins to any other with `then`. This winds up her turban and pulls a [comb](marbling.md) through what is left.
A comb and a swirl move paper about without stretching any part of it to more or less area, so the light and dark survive:

```diffstatic_runner {data-lang=kotlin screenshot="assets/optimal_transport/drawing_then.png" capture="box" open-outputs="true" wait="3.0" timeout="300" embed="true" padding="12" name="optimal-transport-drawing-then" alt="The same portrait in lines, combed into waves from side to side, with the turban twisted into a whorl" scale="2"}
import afield.geometry.marbling.*
import afield.media.image.*

val girl =
    transportDensity(imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").toLinear().resize(384, 452))
val rows =
    (0 until 150).map { k ->
        fline {
            moveTo(0, (k + 0.5) * 452 / 150)
            lineTo(384, (k + 0.5) * 452 / 150)
            color = vec(1.0, 0.94, 0.84, 1.0)
        }
    }

var twist = 2.4
var pull = 26.0
fun draw() {
    // The picture is one map among others: wind up her turban, then draw a comb down through everything.
    val swirl = Swirl(vec(235, 70), angle = twist, radius = 70.0)
    val comb = Comb(vec(0, pull), spacing = 64.0)
    val drawn = rows.inkThrough(girl then swirl then comb, width = 0.62, tolerance = 0.15)
    val sheet = fline {
        rect(-10.0, -40.0, 404.0, 532.0)
        filled = true
        stroked = false
        color = vec(0.04, 0.04, 0.06, 1.0)
    }
    showPlane([sheet] + drawn, window = Rect(-10.0, -40.0, 404.0, 532.0), width = 760, height = 1000, padding = 0.0)
}
controlGroup("then") {
    slider("twist", min = -6.0, max = 6.0, initialValue = twist) {
        twist = it
        draw()
    }
    slider("pull", min = 0.0, max = 60.0, initialValue = pull) {
        pull = it
        draw()
    }
}
draw()
```

[`map.partWay(t)`](reference/graphics.md#density-transport-kt--densitytransport--partway) is the map with everything stopped a fraction `t` of the way, and lines carried through it lie on the picture `morph(t)`
makes. A shader can run these maps too, and then the lines can [move into place while you watch](imaging_examples.md#a-picture-as-a-map-in-a-shader).

A picture's map covers its own rectangle, from 0 to its width and height, and lines stop at the edge. To put the picture somewhere else, join an
`Affine2D`: `girl then Affine2D.translation(500.0, 0.0)`.

The [lines_into_pictures starting point](agent_transcripts.md#lines_into_pictures) has these boxes to change.

??? aside "The method"

    The map is the gradient of a convex function, which satisfies the Monge–Ampère equation
    \( \det(\nabla^2\psi)\, f(\nabla\psi) = g \). It is solved on the second picture's grid with cubic B-splines, by Newton's method with a
    multigrid solver inside, from a coarse grid to a fine one. The error against a map known in closed form falls by four each time
    the grid doubles. Details and numbers are in
    [density_transport.md](https://github.com/OpenEndedGroup/Field4/blob/main/dev_docs/geometry/density_transport.md).

## How different are two distributions?

`sinkhornDivergence(a, b, epsilon)` turns transport into a number that says how far apart two
weighted point sets are. It is the regularised cost of moving `a` onto `b`, minus half the cost of
moving each onto itself, which removes the blur's own contribution: the divergence is zero when the
sets are the same, and close to the real transport cost when they are not. A cloud shifted by `t`
costs \( t^2 \) to move back:

```diffstatic_runner {data-lang=kotlin screenshot="assets/optimal_transport/divergence.png" capture="box" open-outputs="true" wait-output="true" embed="true" padding="12" name="optimal-transport-divergence" alt="four lines of text: shift 0.0 gives divergence 0.00, shift 5.0 gives 24.99, shift 10.0 gives 99.95 and shift 20.0 gives 399.86, each beside t squared"}
// The Sinkhorn divergence between a cloud and the same cloud shifted by t is close to t²,
// the cost of moving it, and is zero at t = 0
val rnd = java.util.Random(7)
val cloud = List(60) { vec(rnd.nextGaussian() * 30, rnd.nextGaussian() * 30) }
val rows =
    [0.0, 5.0, 10.0, 20.0].map { t ->
        val shifted = cloud.map { vec(it.x + t, it.y) }
        val divergence = sinkhornDivergence(cloud, shifted, epsilon = 25.0)
        "shift $t: divergence ${divergence.f2}, t² = ${t * t}"
    }
display("divergence", rows.joinToString("<br>"))
displayOpen("divergence")
```

Unlike a distance between means or histograms, this compares the shapes of the two clouds as well as
where they sit, and it is smooth in the point positions, which is why it is a common training loss
for generated point clouds.

## See also

To place items in a low-dimensional plot from their pairwise distances, see
[Projecting a distance matrix](projection_examples.md).
[Points into structure](spatial_geometry_examples.md) works with coordinates you already have.
