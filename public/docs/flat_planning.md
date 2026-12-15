# Planning car paths in flat space

A car can't drive sideways, so planning its path means planning heading, speed and steering as well as
position, and that is why kinodynamic planning has a reputation for being hard. Clayton Ramsey's
[Kinodynamic planning shouldn't scare you](https://claytonwramsey.com/blog/flat-planning/) (paper:
[arXiv 2603.16059](https://arxiv.org/abs/2603.16059)) shows a shortcut for the large family of
*differentially flat* systems. A kinematic car is one of them: its position `y(t) = (x, y)` over
time fixes everything else.

- heading θ = `atan2(y′ᵧ, y′ₓ)`
- speed = `|y′|`
- curvature = `(y′ × y″) / |y′|³`

So you can plan a car as a curve in the plane, then read the car back off the curve. Field's version
lives in [`afield.geometry.path.planning`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/geometry/path/planning/FlatPlanning.kt),
and its answers are ordinary `FLine`s whose nodes carry `heading`, `speed`, `curvature` and
`travelTime`. That makes it a handy way to get interesting, drivable lines into and out of Field
whether or not there is a car involved.

## 1. One edge: a polynomial and a duration

`FlatPlanning.steer(a, b, r, rho)` joins two `CarState`s (position, heading, speed, and optionally
acceleration and curvature). For each of x and y it uses the polynomial of degree `2r − 1` that
matches the position and its first `r − 1` derivatives at both ends. With `r = 2` that is a cubic
matching position and velocity, so heading and speed; `r = 3` is a quintic that also matches
acceleration and curvature, so the steering wheel doesn't jump where two edges meet. Among all curves
with those ends, this polynomial is the one with the least `∫ |y⁽ʳ⁾|² dt`.

That leaves the duration `T`. Too short and the car has to accelerate hard; too long and it dawdles,
or loops to use up the time. The steering picks the `T` that minimises

```diffstatic {data-lang=text}
J(T) = ∫₀ᵀ |y⁽ʳ⁾(t)|² dt  +  ρ·T
```

where ρ is the price of time. The integral works out to a sum of powers of `T`, so `dJ/dT = 0` is a
polynomial of degree `2r`, and `FlatPlanning.optimalDuration` takes its cheapest positive real root.

This box joins a car leaving east at speed 1 to one arriving northbound at speed 1, at the best
duration (thick yellow) and at 0.6, 2 and 4 times it, and plots `J(T)` beside them with a dot for each:

```diffstatic_runner {data-lang=kotlin screenshot="assets/flat_planning/steer.png" wait="3.0" capture="box" open-outputs="true" padding="20" timeout="300" name="flat-planning-steer" embed=true alt="Left: four curves from the same start, leaving east, to the same goal heading north. The blue short-duration curve cuts inside, the thick yellow best-duration curve is a smooth arc, the orange curve runs east and turns sharply up at the end, and the purple longest one overshoots in a wide loop below the goal before arriving. Right: the cost against duration, a steep drop to a minimum at the yellow dot and then a straight rise through the orange and purple dots."}
import afield.geometry.path.planning.*

// Two car states: leaving east at speed 1, arriving heading north at speed 1.
val start = CarState(0.0, 0.0, 0.0, 1.0)
val goal = CarState(4.0, 3.0, PI / 2, 1.0)
val r = 3
val rho = 1.0

val best = FlatPlanning.optimalDuration(start, goal, r, rho)
val bestCost = FlatPlanning.cost(start, goal, r, rho, best)
val colors = [vec(0.4, 0.7, 1.0, 1.0), vec(1.0, 0.85, 0.3, 1.0), vec(1.0, 0.5, 0.3, 1.0), vec(0.8, 0.4, 1.0, 1.0)]
val factors = [0.6, 1.0, 2.0, 4.0]

// planning units -> drawing units, with y up
fun view(f: FLine) = f * vec(60.0, -60.0, 1.0)

val curves = factors.mapIndexed { i, f ->
    val s = FlatPlanning.steer(start, goal, best * f, r, rho)
    val peak = (0..40).maxOf { s.speed(s.duration * it / 40) }
    println("T = " + s.duration.f2 + "   cost " + s.cost.f2 + "   peak speed " + peak.f2)
    view(s.toFLine(80)).apply {
        color = colors[i]
        thickness = if (f == 1.0) 3.0 else 1.5
    }
}

// J(T) = effort + rho T beside the curves, clipped at three times the minimum
val plotLeft = 360.0
val tMax = best * 4.4
fun plotPoint(t: Double) = vec(
    plotLeft + t / tMax * 300.0,
    -FlatPlanning.cost(start, goal, r, rho, t).coerceAtMost(3 * bestCost) / (3 * bestCost) * 200.0,
    0.0,
)
val cost = fline {
    for (i in 0..300) {
        val t = best * 0.45 + i / 300.0 * (tMax - best * 0.45)
        if (i == 0) moveTo(plotPoint(t)) else lineTo(plotPoint(t))
    }
    color = vec(0.85, 0.85, 0.85, 1.0)
    thickness = 1.5
}
val marks = factors.mapIndexed { i, f ->
    fline {
        moveTo(plotPoint(best * f))
        pointed = true
        pointSize = 2.5
        stroked = false
        color = colors[i]
    }
}
val axes = fline {
    moveTo(plotLeft, -210.0)
    lineTo(plotLeft, 0.0)
    lineTo(plotLeft + 310.0, 0.0)
    color = vec(0.5, 0.5, 0.5, 1.0)
}

lines(*(curves + marks + cost + axes).toTypedArray(), w = 900.0, h = 300.0, fitToSize = true)
```

The best duration is 5.08 s at a cost of 5.76. At 0.6 times that the car has to reach 2.46 to get
there in time, and the cost is 26.5; at twice and four times it, the effort is almost nothing and the
cost is almost all `ρT`, while the curve wanders further to use up the time.

## 2. Any curve is a path

Flatness also works the other way round: any smooth curve you draw is something a car could drive,
and the flat map tells you how it is pointing. This box takes waypoints every 50 pixels along a
squiggle, gives each the squiggle's tangent as its heading, joins them with steerings, and draws a car
at every 18th node of the result, turned to that node's `heading`:

```diffstatic_runner {data-lang=kotlin screenshot="assets/flat_planning/squiggle.png" wait="3.0" capture="box" open-outputs="true" padding="20" timeout="300" name="flat-planning-squiggle" embed=true alt="A pale grey hand-drawn squiggle with a thin blue planned path running along it, and orange car outlines spaced along the path, each pointed along the curve, round two bends and a final hook."}
import afield.geometry.path.planning.*

// A hand-drawn squiggle (in pixels, y down) to drive along.
val squiggle = fline {
    moveTo(0, 0)
    cubicTo(80, -120, 160, 120, 240, 0)
    cubicTo(300, -90, 380, -60, 420, 40)
    cubicTo(450, 120, 360, 160, 330, 90)
}

// Waypoints every 50 px along it, each taking the squiggle's own tangent as its heading, at 60 px/s.
// Time is priced in pixels too, so rho is large.
val dense = squiggle.samplePoints(2000)
fun tangent(i: Int): Double {
    val a = dense[(i - 2).coerceAtLeast(0)]
    val b = dense[(i + 2).coerceAtMost(dense.size - 1)]
    return atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble())
}
val picked = mutableListOf(0)
for (i in dense.indices) {
    val last = dense[picked.last()]
    if (hypot((dense[i].x - last.x).toDouble(), (dense[i].y - last.y).toDouble()) >= 50.0) picked += i
}
picked += dense.lastIndex
val waypoints = picked.map { CarState(dense[it].x.toDouble(), dense[it].y.toDouble(), tangent(it), 60.0) }

// Chain steerings between them; the FLine that comes back carries heading and speed per node.
val legs = waypoints.zipWithNext { a, b -> FlatPlanning.steer(a, b, r = 3, rho = 20000.0) }
val path = FLine()
var clock = 0.0
for (leg in legs) {
    leg.toFLine(24, path, clock)
    clock += leg.duration
}
println(
    legs.size.toString() +
        " legs, " +
        clock.f1 +
        " s, speed " +
        path.nodes.minOf { it.speed!! }.f1 +
        " to " +
        path.nodes.maxOf { it.speed!! }.f1 +
        " px/s",
)

// A car outline turned to a node's heading: a 24 x 12 box with a pointed front.
fun car(x: Double, y: Double, heading: Double) = fline {
    val corners = [[-12.0, -6.0], [12.0, -6.0], [17.0, 0.0], [12.0, 6.0], [-12.0, 6.0]]
    corners.forEachIndexed { i, (u, v) ->
        val px = x + u * cos(heading) - v * sin(heading)
        val py = y + u * sin(heading) + v * cos(heading)
        if (i == 0) moveTo(px, py) else lineTo(px, py)
    }
    close()
    color = vec(1.0, 0.75, 0.3, 1.0)
    thickness = 1.5
}
val cars =
    path.nodes.filterIndexed { i, _ -> i % 18 == 0 }.map { car(it.to.x.toDouble(), it.to.y.toDouble(), it.heading!!) }

squiggle.apply {
    color = vec(1.0, 1.0, 1.0, 0.25)
    thickness = 6.0
}
path.apply {
    color = vec(0.45, 0.8, 1.0, 1.0)
    thickness = 1.5
}
lines(squiggle, path, *cars.toTypedArray(), w = 900.0, h = 330.0, fitToSize = true)
```

The coordinates are in pixels, so the price of time is in pixels too, hence `rho = 20000.0`. The
14 legs take 12.5 s and the speed stays between 46 and 60 px/s.

## 3. A plan around walls

`planFlat(start, goal, world)` is a sampling planner over these steerings. A `FlatWorld` turns
obstacle `FLine`s into polygons, grows them by a clearance (half the car's width), and checks each
steering at points closer together than that. The planner is an RRT: each step samples a free
position with a random heading and speed, steers to it from whichever of the eight nearest tree nodes
reaches it most cheaply without hitting anything, and tries to steer from every new node to the goal.
With a fixed `seed` it gives the same plan every time.

```diffstatic_runner {data-lang=kotlin screenshot="assets/flat_planning/plan.png" wait="3.0" capture="box" open-outputs="true" padding="20" timeout="300" name="flat-planning-plan" embed=true alt="A square room with three grey walls making a zigzag. A faint blue scribble of tree edges fills the free space; a bright blue path starts at the bottom left heading up, swings right over the first wall, down and under the middle wall, up past the third wall and ends at the top right heading up, with orange car outlines along it."}
import afield.geometry.path.planning.*

// A 10 x 10 room with three walls; the car is 0.3 wide, so walls are grown by that.
fun wall(x0: Double, y0: Double, x1: Double, y1: Double) = fline {
    moveTo(x0, y0)
    lineTo(x1, y0)
    lineTo(x1, y1)
    lineTo(x0, y1)
    close()
}
val walls = [wall(2.5, 0.0, 3.1, 6.5), wall(5.2, 3.5, 5.8, 10.0), wall(7.6, 0.0, 8.2, 6.0)]
val world = FlatWorld(walls, 0.0, 0.0, 10.0, 10.0, clearance = 0.3)

val start = CarState(1.0, 1.0, PI / 2, 0.5)
val goal = CarState(9.2, 9.0, PI / 2, 0.5)
val plan = planFlat(start, goal, world, r = 3, rho = 1.0, seed = 3L, iterations = 2500, maxEdge = 2.5)
println(
    "found " +
        plan.found +
        " after " +
        plan.iterations +
        " samples, " +
        plan.tree.size +
        " tree edges, " +
        plan.path.size +
        " legs, " +
        plan.duration.f1 +
        " s, cost " +
        plan.cost.f1,
)

// planning units -> drawing units, with y up
fun view(f: FLine) = f * vec(50.0, -50.0, 1.0)

fun car(s: CarState) = fline {
    val corners = [[-0.24, -0.12], [0.24, -0.12], [0.34, 0.0], [0.24, 0.12], [-0.24, 0.12]]
    corners.forEachIndexed { i, (u, v) ->
        val px = s.x + u * cos(s.heading) - v * sin(s.heading)
        val py = s.y + u * sin(s.heading) + v * cos(s.heading)
        if (i == 0) moveTo(px, py) else lineTo(px, py)
    }
    close()
    color = vec(1.0, 0.75, 0.3, 1.0)
    thickness = 1.5
}

val room = view(wall(0.0, 0.0, 10.0, 10.0)).apply { color = vec(0.5, 0.5, 0.5, 1.0) }
val solid = walls.map {
    view(it).apply {
        filled = true
        stroked = false
        color = vec(0.55, 0.55, 0.6, 0.8)
    }
}
val tree = view(plan.treeFLine()).apply {
    color = vec(0.5, 0.7, 1.0, 0.4)
    thickness = 0.75
}
val path = view(plan.toFLine()).apply {
    color = vec(0.45, 0.85, 1.0, 1.0)
    thickness = 2.5
}
val cars = (0..24).map { view(car(plan.stateAt(plan.duration * it / 24))) }

lines(room, *solid.toTypedArray(), tree, path, *cars.toTypedArray(), w = 560.0, h = 560.0, fitToSize = true)
```

It finds a path of 7 legs and 34.9 s. The faint tangle is every steering the tree kept. Each leg ends
in a state the RRT sampled, with a matching heading, speed and curvature on both sides, so the
path is smooth all the way and the cars point along it without being told how. The small loop above
the first wall is where the tree joined two sampled states whose speeds and headings were a poor
match; the plan keeps it because the RRT never revisits an edge once it is in the tree.

## 4. Where it breaks: at rest

The flat map divides by speed. When the car stands still `y′ = 0` and has no direction, so a
`CarState` at rest gives the steering no heading at all. Here three cars at the origin are asked to
reach the same state, heading west at speed 1. The first two are at rest, one facing east and one
facing west; the third is moving east at 0.8:

```diffstatic_runner {data-lang=kotlin screenshot="assets/flat_planning/rest.png" wait="3.0" capture="box" open-outputs="true" padding="20" timeout="300" name="flat-planning-rest" embed=true alt="Three panels. In the first two a car outline at the start, one pointing right and one pointing left, is joined to a grey goal car at the upper left by the same curve. In the third a car moving right curves forward and swings round in a hook before heading up and left to the goal."}
import afield.geometry.path.planning.*

// Three starts at the origin, all asked to reach the same state heading west at speed 1.
val goal = CarState(-3.0, 1.5, PI, 1.0)
val starts = [
    "at rest, facing east" to CarState(0.0, 0.0, 0.0, 0.0),
    "at rest, facing west" to CarState(0.0, 0.0, PI, 0.0),
    "moving east at 0.8" to CarState(0.0, 0.0, 0.0, 0.8),
]
val colors = [vec(1.0, 0.5, 0.3, 1.0), vec(0.45, 0.85, 1.0, 1.0), vec(1.0, 0.85, 0.3, 1.0)]

// planning units -> drawing units, with y up
fun view(f: FLine) = f * vec(80.0, -80.0, 1.0)

fun car(s: CarState, c: Vec4) = fline {
    val corners = [[-0.24, -0.12], [0.24, -0.12], [0.34, 0.0], [0.24, 0.12], [-0.24, 0.12]]
    corners.forEachIndexed { i, (u, v) ->
        val px = s.x + u * cos(s.heading) - v * sin(s.heading)
        val py = s.y + u * sin(s.heading) + v * cos(s.heading)
        if (i == 0) moveTo(px, py) else lineTo(px, py)
    }
    close()
    color = c
    thickness = 1.5
}

val drawn =
    starts
        .mapIndexed { i, (name, s) ->
            val leg = FlatPlanning.steer(s, goal, r = 3, rho = 1.0)
            println(
                name +
                    ": leaves at heading " +
                    Math.toDegrees(leg.heading(0.0)).f0 +
                    " degrees, T = " +
                    leg.duration.f2,
            )
            // offset each row so the three can be compared side by side
            val dx = i * 4.6
            [
                view(leg.toFLine(80)).apply {
                    color = colors[i]
                    thickness = 2.0
                },
                view(car(s, colors[i])),
                view(car(goal, vec(0.7, 0.7, 0.7, 1.0))),
            ].map { it + vec(dx * 80.0, 0.0, 0.0) }
        }
        .flatten()

lines(*drawn.toTypedArray(), w = 900.0, h = 260.0, fitToSize = true)
```

The two cars at rest get exactly the same curve and leave at 126°, straight toward where the goal
pulls them, whichever way they were facing. The moving car keeps its heading. For a real car, a
standing start has to be planned with a small speed, or with a turn-in-place as a separate step.
`FlatSteering.heading` reports the direction the car will start to move in, which can differ from
the heading it was given.

## 5. Change r and ρ

This box replans as you move its sliders. Higher `r` matches more derivatives and gives smoother,
slower-turning paths; higher ρ makes time expensive, so the car drives faster and turns wider. If you
draw rectangles or ellipses on the drawing layer (Alt+D) in the 500-pixel square below the box's
top-left corner, the box uses them as the walls instead of its own two.

```diffstatic_runner {data-lang=kotlin screenshot="assets/flat_planning/demo.png" wait="3.0" capture="box" open-outputs="true" padding="20" timeout="300" name="flat-planning-demo" embed=true alt="Two sliders, r set to 3 and rho set to 1.00, above a square room with two grey walls, a faint tree and a bright blue path weaving between them. A line below reads r = 3, rho = 1.00 and the number of legs, the duration and the top speed."}
import afield.geometry.path.planning.*

// Walls come from rectangles and ellipses on the drawing layer (Alt+D) inside the 500 px square
// below this box's top-left corner, at 50 px per planning unit; with none drawn, these two.
fun wall(x0: Double, y0: Double, x1: Double, y1: Double) = fline {
    moveTo(x0, y0)
    lineTo(x1, y0)
    lineTo(x1, y1)
    lineTo(x0, y1)
    close()
}
val drawn =
    notation.shapes
        .map { mark ->
            (mark.toFLine() - vec(frame.x, frame.y, 0.0)) * vec(1.0 / 50, -1.0 / 50, 1.0) + vec(0.0, 10.0, 0.0)
        }
        .filter { f -> f.nodes.all { n -> n.toOrNull == null || (n.to.x in 0f..10f && n.to.y in 0f..10f) } }
val walls = drawn.ifEmpty { [wall(3.0, 0.0, 3.6, 6.5), wall(6.4, 3.5, 7.0, 10.0)] }
val world = FlatWorld(walls, 0.0, 0.0, 10.0, 10.0, clearance = 0.3)
val start = CarState(1.0, 1.0, PI / 2, 0.5)
val goal = CarState(9.0, 9.0, PI / 2, 0.5)

// planning units -> drawing units, with y up
fun view(f: FLine) = f * vec(50.0, -50.0, 1.0)

var order = 3
var rho = 1.0

fun replan() {
    val plan = planFlat(start, goal, world, r = order, rho = rho, seed = 3L, iterations = 1500, maxEdge = 2.5)
    val solid = walls.map {
        view(it).apply {
            filled = true
            stroked = false
            color = vec(0.55, 0.55, 0.6, 0.8)
        }
    }
    val tree = view(plan.treeFLine()).apply {
        color = vec(0.5, 0.7, 1.0, 0.35)
        thickness = 0.75
    }
    val path = view(plan.toFLine()).apply {
        color = vec(0.45, 0.85, 1.0, 1.0)
        thickness = 2.5
    }
    val room = view(wall(0.0, 0.0, 10.0, 10.0)).apply { color = vec(0.5, 0.5, 0.5, 1.0) }
    lines(room, *solid.toTypedArray(), tree, path, w = 500.0, h = 500.0, fitToSize = true)
    val top = plan.path.flatMap { s -> (0..20).map { s.speed(s.duration * it / 20) } }.maxOrNull() ?: 0.0
    markdown(
        "plan",
        "**r = $order, rho = ${rho.f2}**: " +
            (if (plan.found) "${plan.path.size} legs, ${plan.duration.f1} s, top speed ${top.f2}"
            else "no path in ${plan.iterations} samples"),
    )
}

slider("r", min = 1.0, max = 4.0, step = 1.0, initialValue = 3.0, channel = "order") {
    order = it.toInt()
    replan()
}
slider("rho", min = 0.05, max = 10.0, step = 0.05, initialValue = 1.0, channel = "rho") {
    rho = it
    replan()
}
replan()
```

The [`flat_planning`](agent_transcripts.md#flat_planning) starting point builds sections 1, 3 and 5
as boxes.

## Reference

- `CarState(x, y, heading, speed, acceleration, curvature)`, a car at one instant.
- `FlatPlanning.steer(a, b, r, rho)` and `steer(a, b, duration, r)` return a `FlatSteering`, with
  `position(t)`, `heading(t)`, `speed(t)`, `curvature(t)`, `stateAt(t)`, `cost` and `toFLine()`.
- `FlatPlanning.optimalDuration`, `cost`, `durationPolynomial` and `polynomialRoots` expose the
  duration solve.
- `FlatWorld(obstacles, minX, minY, maxX, maxY, clearance)` and `planFlat(start, goal, world, ...)`
  return a `FlatPlan` with `path`, `tree`, `toFLine()`, `treeFLine()` and `stateAt(t)`.

## Where to go next

- [Push-T: planning with a learned world model](pusht_planning.md) plans by sampling too, but
  through a learned model of the dynamics rather than an exact flat map.
- [Braitenberg vehicles with memory](braitenberg_vehicles.md) drives vehicles by reacting, with no
  plan at all.
- [FLine examples](fline_examples.md) covers what you can do with the lines a plan returns.
- The method, its derivation and an OMPL implementation are in Clayton Ramsey's post and paper,
  linked at the top.
