# Physics: particles, constraints and cloth

Make a sheet of cloth, pin some of its particles, and watch it settle. Field's particle solver
uses distance constraints to hold the sheet together; `Cloth` sets up the rectangular grid for you.
`SimdVerlet.debugLines()` draws the solver's state, so you can see the particles and their
connections as you adjust it.

For solid shapes that fall, stack and collide, go to
[Rigid bodies in the plane](#rigid-bodies-in-the-plane).

The solver runs on the CPU. Its debug drawing is made of `FLine`s: show them in a box with
`showPlane`, use `Box.lines` for a 3D view, or send them to a Field 4 renderer.

The API is in the [codebase reference](reference/simulation.md). This page covers the thing that
surprises people: `stiffness` and `iterations` act as one knob.

!!! note "If you just want the cloth on screen"
    Open the [`cloth_simdverlet_start`](agent_transcripts.md#cloth_simdverlet_start) starting point
    from Field's welcome screen: a 20 × 10 sheet, an explicit `loop { }`,
    and the debug view, already hanging. Come back here when you want to change the numbers.
    [Frames and the Animation Loop](animation_time_model.md#a-physics-system-in-the-loop) has the same
    scene as a moving picture, and explains why an integrator wants a fixed `dt`.

---

## What the solver holds

A `SimdVerlet.State3` is structure-of-arrays: `x`, `y`, `z`, the previous positions `px`, `py`, `pz`,
the force accumulators `ax`, `ay`, `az`, and an optional `invMass`. A particle is an *index* into all
of those at once, not an object. `SimdVerlet.State3.empty()` gives you an empty one; the simulation
grows it as things are added.

Two consequences of that layout:

- **`invMass == 0` means pinned.** There is no `pinned` flag. Infinite mass is how a particle is
  nailed down, and it is why `Cloth.pin` needs a state that actually has an `invMass` array.
- **The accumulators are scratch.** `step()` **zeroes** `ax/ay/az` at the top of every frame, then
  rebuilds them from gravity, the per-particle force generators, the registered
  `bulkForces`, the `accumulateForces` argument, and finally the constraint solve. Anything you write
  into `ax` *before* calling `step()` is thrown away. Inject forces through a generator or through
  `accumulateForces`, never by pre-accumulating.

  Two more stages run *after* integration, and they are not forces at all: every registered
  `positionProjections` pass (colliders move particles directly), then every `constraintEdits` pass
  (tearing removes constraint slots). See [the world layer](#also-in-the-box) below. The reason they
  are projections and edits rather than forces is the equivalence this page is about.

## Constraints are directed, and there are four of them

`DirectedConstraints4` gives every particle **four outgoing slots**: four neighbour indices, four
rest lengths, four stiffnesses, in parallel arrays. Four because that is exactly the
up/down/left/right neighbourhood of an interior particle in a grid: a cloth's whole topology fits
with nothing spare.

*Directed* is literal: a constraint `i → j` writes its correction **only to `i`**. It
never scatters back to `j`, and that restriction is what makes the solve fast: with no scatter
writes, disjoint particle ranges can be solved on separate threads with a scratch buffer each, and
the whole inner loop vectorises through the JDK Incubator Vector API.

The price is that a symmetric spring is *two* constraints, and it is entirely possible to wire only
one of them. A one-way constraint is a real, useful thing — and also the classic bug. Keep it in
mind for [the debug view](#the-debug-view-draws-what-the-solver-holds) at the bottom of this page.

---

## The two knobs are one knob

Here is the intuition you are probably importing from somewhere else. In a position-based or
Gauss–Seidel solver, each iteration moves the particles and the next iteration sees the result, so
more iterations means a better-converged solve at the same stiffness: `iterations` buys you accuracy
and `stiffness` sets the material.

**That is not this solver.** `solveDirectedDist4InPlaceRange` runs its `iterations` passes over the
same unchanged positions, and each pass *adds* its correction into `ax/ay/az`. Nothing moves in
between; the integrator runs once, afterwards, on the sum. So

> N iterations at stiffness *k* are one iteration at stiffness *N·k*.

`iterations` does not buy convergence. It multiplies your spring constant. The only number the sheet
can feel is the **product**.

So take one product and split it four ways. Same cloth, same gravity, same `dt`, same 200 frames;
the only difference is where the factors of `stiffness × iterations = 960` sit.

```diffstatic_runner {data-lang=kotlin screenshot="assets/physics/equivalence.png" wait="4.0" capture="box" open-outputs="true" w="1020" h="820" padding="14" name="physics-equivalence"}
:::static
import afield.simulation.physics.*

:::fold the sheet, and a ruler for comparing two of them
/*
A 20 x 10 sheet hanging from every fourth particle of row 0. The plane view has y growing DOWN
the screen, so row 0 is the top and gravity is +y. Curvature is off: springs only, so that the
only thing in the picture is the thing being tested.
*/
fun sheet(stiffness: Float) =
    SimdVerlet(SimdVerlet.State3.empty())
        .addCloth(
            width = 20,
            height = 10,
            spacing = 0.5f,
            stiffness = stiffness,
            curvatureStrength = 0f,
            pinned = { col, row -> row == 0 && col % 4 == 0 },
        )

// The largest distance between corresponding particles of two sheets, in world units. Spacing is
// 0.5, so anything below ~1e-3 is invisible and anything below ~1e-6 is arithmetic noise.
fun apart(a: Cloth, b: Cloth): Double {
    var worst = 0.0
    for (k in 0 until a.count) {
        val i = a.base + k
        val j = b.base + k
        val dx = (a.sim.state.x[i] - b.sim.state.x[j]).toDouble()
        val dy = (a.sim.state.y[i] - b.sim.state.y[j]).toDouble()
        val dz = (a.sim.state.z[i] - b.sim.state.z[j]).toDouble()
        worst = maxOf(worst, sqrt(dx * dx + dy * dy + dz * dz))
    }
    return worst
}

// Frame every panel identically, on a window that just contains all of them — so the panels are
// comparable AND none of them is mostly empty. cellHeight then follows the window's aspect.
fun fit(cloths: List<Cloth>, pad: Double = 0.5): Rect {
    var x0 = Double.MAX_VALUE
    var y0 = Double.MAX_VALUE
    var x1 = -Double.MAX_VALUE
    var y1 = -Double.MAX_VALUE
    for (c in cloths) for (i in c.base until c.end) {
        x0 = minOf(x0, c.sim.state.x[i].toDouble())
        x1 = maxOf(x1, c.sim.state.x[i].toDouble())
        y0 = minOf(y0, c.sim.state.y[i].toDouble())
        y1 = maxOf(y1, c.sim.state.y[i].toDouble())
    }
    return Rect(x0 - pad, y0 - pad, (x1 - x0) + 2 * pad, (y1 - y0) + 2 * pad)
}
:::endfold
// Four splits of one product. 60 x 16 is what the starting point ships.
val splits = [60f to 16, 120f to 8, 240f to 4, 960f to 1]
val cloths = splits.map { (k, _) -> sheet(k) }

repeat(200) {
    splits.forEachIndexed { n, (_, iterations) ->
        cloths[n].step(dt = 1f / 60f, damping = 0.99f, gravity = 2f, iterations = iterations)
    }
}

// Every sheet measured against the last one — one iteration at the full product.
val reference = cloths.last()
val gaps = cloths.map { apart(it, reference) }
:::fold draw the four sheets on one shared window
val window = fit(cloths)
showPlaneGrid(
    *splits
        .mapIndexed { n, (k, iterations) ->
            val gap =
                if (n == splits.lastIndex) "the reference"
                else "furthest particle from the 960 x 1 sheet: ${"%.3g".format(gaps[n])} world units"
            "stiffness ${k.toInt()} x $iterations iterations\n$gap" to cloths[n].sim.debugLines()
        }
        .toTypedArray(),
    columns = 2,
    cellWidth = 470,
    cellHeight = (470 * window.h / window.w).toInt(),
    window = window,
)
:::endfold
```

![Four panels of the same hanging cloth, solved as stiffness 60 by 16 iterations, 120 by 8, 240 by 4 and 960 by 1. The four sheets have the same shape, the same festoons between the five pins and the same depth of sag; each caption reports the furthest any particle sits from the corresponding particle of the 960-by-1 sheet.](assets/physics/equivalence.png)

The four settings give one sheet. The captions show how far the furthest particle strays from the
reference: a tiny fraction of the grid spacing, after two hundred frames. Turning `iterations` up to
tighten the drape turns `stiffness` up by the same factor, and setting `stiffness` directly gets
there at a fraction of the cost.

### Where floating point catches up

The equivalence is exact in real arithmetic and *not quite* exact in `float`: adding `k·e` sixteen
times is not the same rounding as adding `16k·e` once. A hanging sheet amplifies small differences,
so that last-bit difference does not stay last-bit. Below is the same four runs with the gap measured
every frame, plotted as its base-10 logarithm.

```diffstatic_runner {data-lang=kotlin screenshot="assets/physics/equivalence_drift.png" wait="4.0" capture="box" open-outputs="true" w="1080" h="620" padding="14" name="physics-equivalence-drift"}
:::static
import afield.simulation.physics.*

:::fold the same sheet and ruler as above
fun sheet(stiffness: Float) =
    SimdVerlet(SimdVerlet.State3.empty())
        .addCloth(
            width = 20,
            height = 10,
            spacing = 0.5f,
            stiffness = stiffness,
            curvatureStrength = 0f,
            pinned = { col, row -> row == 0 && col % 4 == 0 },
        )

fun apart(a: Cloth, b: Cloth): Double {
    var worst = 0.0
    for (k in 0 until a.count) {
        val i = a.base + k
        val j = b.base + k
        val dx = (a.sim.state.x[i] - b.sim.state.x[j]).toDouble()
        val dy = (a.sim.state.y[i] - b.sim.state.y[j]).toDouble()
        val dz = (a.sim.state.z[i] - b.sim.state.z[j]).toDouble()
        worst = maxOf(worst, sqrt(dx * dx + dy * dy + dz * dz))
    }
    return worst
}
:::endfold
val splits = [60f to 16, 120f to 8, 240f to 4, 960f to 1]
val cloths = splits.map { (k, _) -> sheet(k) }
val traces = splits.dropLast(1).map { mutableListOf<Number>() }

repeat(400) {
    splits.forEachIndexed { n, (_, iterations) ->
        cloths[n].step(dt = 1f / 60f, damping = 0.99f, gravity = 2f, iterations = iterations)
    }
    // Floor the log at 1e-12 so a frame where two sheets are bit-identical stays on the axis
    // instead of going to negative infinity.
    for (n in traces.indices) {
        traces[n] += log10(maxOf(apart(cloths[n], cloths.last()), 1e-12))
    }
}
:::fold plot the three gaps
showSignals(
    *splits
        .dropLast(1)
        .mapIndexed { n, (k, iterations) ->
            "${k.toInt()} x $iterations  vs  960 x 1" to traces[n].toList()
        }
        .toTypedArray(),
    channel = "main",
    title = "Same product, different rounding: gap to the 960 x 1 sheet",
    xTitle = "frame",
    yTitle = "log10(furthest particle, world units)",
)
:::endfold
```

![A line plot of three traces over 400 frames, showing the base-ten logarithm of the largest distance between corresponding particles of a 60-by-16, 120-by-8 and 240-by-4 sheet and the 960-by-1 sheet.](assets/physics/equivalence_drift.png)

The gap climbs by many orders of magnitude in the first hundred frames, then levels off and stays
flat. Damping and a sheet that has found its drape put a ceiling on the amplification, so the
difference settles far below anything you could see.

Two algebraically identical settings therefore give the same-looking cloth, but not the same array
of floats. If you need a run to reproduce bit-exactly (for a recording or a regression test), pin
the split as well as the product.

### Tune the product

Because there is only one number, there is only one ladder to climb. Same sheet, same 400 frames, and
the worst strain any single constraint reaches at any point in the run: `|length − rest| / rest`,
where 100 % means a spring stretched to twice its rest length.

```diffstatic_runner {data-lang=kotlin screenshot="assets/physics/tuning_ladder.png" wait="6.0" capture="box" open-outputs="true" w="1660" h="1000" padding="14" name="physics-tuning-ladder"}
:::static
import afield.simulation.physics.*

:::fold the sheet, and a strain meter that reads the solver's own rest lengths
fun sheet(stiffness: Float, curvature: Float = 0f) =
    SimdVerlet(SimdVerlet.State3.empty())
        .addCloth(
            width = 20,
            height = 10,
            spacing = 0.5f,
            stiffness = stiffness,
            curvatureStrength = curvature,
            pinned = { col, row -> row == 0 && col % 4 == 0 },
        )

// Worst |length - rest| / rest over every live slot of every particle. Read straight out of the
// constraint set, so it is the strain the SOLVER thinks it has, not one recomputed from the grid.
fun strain(cloth: Cloth): Double {
    val c = cloth.constraints
    val s = cloth.sim.state
    var worst = 0.0
    for (i in cloth.base until cloth.end) {
        val neighbours: IntArray = [c.n0[i], c.n1[i], c.n2[i], c.n3[i]]
        val rests: FloatArray = [c.r0[i], c.r1[i], c.r2[i], c.r3[i]]
        val stiffs: FloatArray = [c.s0[i], c.s1[i], c.s2[i], c.s3[i]]
        for (slot in 0 until 4) {
            val j = neighbours[slot]
            if (j < 0 || stiffs[slot] == 0f || rests[slot] <= 0f) continue
            val dx = (s.x[i] - s.x[j]).toDouble()
            val dy = (s.y[i] - s.y[j]).toDouble()
            val dz = (s.z[i] - s.z[j]).toDouble()
            val length = sqrt(dx * dx + dy * dy + dz * dz)
            worst = maxOf(worst, abs(length - rests[slot]) / rests[slot])
        }
    }
    return worst
}

// Frame every panel identically, on a window that just contains all of them — so the panels are
// comparable AND none of them is mostly empty. cellHeight then follows the window's aspect.
fun fit(cloths: List<Cloth>, pad: Double = 0.5): Rect {
    var x0 = Double.MAX_VALUE
    var y0 = Double.MAX_VALUE
    var x1 = -Double.MAX_VALUE
    var y1 = -Double.MAX_VALUE
    for (c in cloths) for (i in c.base until c.end) {
        x0 = minOf(x0, c.sim.state.x[i].toDouble())
        x1 = maxOf(x1, c.sim.state.x[i].toDouble())
        y0 = minOf(y0, c.sim.state.y[i].toDouble())
        y1 = maxOf(y1, c.sim.state.y[i].toDouble())
    }
    return Rect(x0 - pad, y0 - pad, (x1 - x0) + 2 * pad, (y1 - y0) + 2 * pad)
}
:::endfold
// Run one setting for 400 frames. If it blows up, stop at the first non-finite frame and rewind the
// positions to the last finite one, so the panel shows the last state that was still a cloth.
fun runLadder(stiffness: Float, iterations: Int, curvature: Float = 0f): Triple<Cloth, Double, Int> {
    val cloth = sheet(stiffness, curvature)
    val s = cloth.sim.state
    val lastX = s.x.copyOf()
    val lastY = s.y.copyOf()
    val lastZ = s.z.copyOf()
    var peak = 0.0
    var blewUpAt = -1
    for (frame in 1..400) {
        cloth.step(dt = 1f / 60f, damping = 0.99f, gravity = 2f, iterations = iterations)
        val now = strain(cloth)
        if (!now.isFinite()) {
            blewUpAt = frame
            break
        }
        peak = maxOf(peak, now)
        s.x.copyInto(lastX)
        s.y.copyInto(lastY)
        s.z.copyInto(lastZ)
    }
    if (blewUpAt > 0) {
        lastX.copyInto(s.x)
        lastY.copyInto(s.y)
        lastZ.copyInto(s.z)
    }
    return Triple(cloth, peak, blewUpAt)
}

// Each rung twice: springs alone, and again with the curvature force the starting place ships,
// because that is the difference between this ladder and the one in dev_docs.
val ladder =
    [0.8f to 8, 8f to 8, 20f to 16, 60f to 16].map { (k, i) ->
        Triple(k to i, runLadder(k, i), runLadder(k, i, curvature = 100f))
    }
:::fold draw the ladder on one shared window, so the rungs are comparable
fun verdict(result: Triple<Cloth, Double, Int>): String {
    val (_, peak, blewUpAt) = result
    return if (blewUpAt > 0) "NOT FINITE from frame $blewUpAt" else "${(peak * 100).f0} %"
}

val window = fit(ladder.map { it.second.first })
showPlaneGrid(
    *ladder
        .map { (setting, bare, curved) ->
            val (k, iterations) = setting
            "stiffness $k x $iterations  (product ${(k * iterations).f0})\n" +
                "peak strain ${verdict(bare)}  ·  with curvature 100: ${verdict(curved)}" to bare.first.sim.debugLines()
        }
        .toTypedArray(),
    columns = 4,
    cellWidth = 380,
    cellHeight = (380 * window.h / window.w).toInt(),
    window = window,
)
:::endfold
```

![Four panels of the same cloth at stiffness-times-iterations products of 6, 64, 320 and 960, drawn on one shared window so the rungs are comparable. At product 6 the sheet has stretched into a tall narrow web that fills the frame; at 64 it is a recognisable but slack cloth; at 320 and 960 it is a sheet with shallow festoons between the pins. Each caption gives the product and the worst strain reached during four hundred frames, with and without the curvature force.](assets/physics/tuning_ladder.png)

At the lowest product some springs stretch to many times their rest length, which is why that panel
is a tall web rather than a cloth. Strain falls as the product rises, up to the 960 the starting
point ships.

Strain falls more slowly than the product rises. The captions are peaks over the whole run, reached
while the sheet is still falling, so they are not the sag at rest. Measure the strain in your own
scene rather than interpolating these.

The second half of each caption adds the curvature force, and it does not give you strain headroom.
At 100 it makes every rung a little worse, a few percent at the stiff end. The curvature pass
adds into the same `ax/ay/az` the springs do, so at these strengths it is one more load on the sheet
rather than a stiffener.

??? aside "The repository records a different ladder"
    [`SIMDVERLET_4_CONSTRAINTS.md`](https://github.com/OpenEndedGroup/Field4/blob/main/dev_docs/physics/SIMDVERLET_4_CONSTRAINTS.md) runs the same four rungs and reports different
    numbers. Those are settled values read off a box that has stopped moving, on a scene with the
    curvature force on; the captions here are peaks over the fall with curvature off. The ordering
    is the same.

### Divergence at the high end

At a high enough product the solve does what explicit integration does: the correction overshoots,
the overshoot is corrected harder, and the run stops being a number. Nothing is clamped. The first
step that leaves a coordinate non-finite prints a warning in the box's output naming the step size
and iteration count, and `sim.diverged` turns true.

The strain trace carries plenty of warning before the `NaN` arrives, for anyone who is watching it.

```diffstatic_runner {data-lang=kotlin screenshot="assets/physics/divergence.png" wait="5.0" capture="box" open-outputs="true" w="1200" h="620" padding="14" name="physics-divergence"}
:::static
import afield.simulation.physics.*

:::fold the sheet and the strain meter, exactly as above
fun sheet(stiffness: Float) =
    SimdVerlet(SimdVerlet.State3.empty())
        .addCloth(
            width = 20,
            height = 10,
            spacing = 0.5f,
            stiffness = stiffness,
            curvatureStrength = 0f,
            pinned = { col, row -> row == 0 && col % 4 == 0 },
        )

fun strain(cloth: Cloth): Double {
    val c = cloth.constraints
    val s = cloth.sim.state
    var worst = 0.0
    for (i in cloth.base until cloth.end) {
        val neighbours: IntArray = [c.n0[i], c.n1[i], c.n2[i], c.n3[i]]
        val rests: FloatArray = [c.r0[i], c.r1[i], c.r2[i], c.r3[i]]
        val stiffs: FloatArray = [c.s0[i], c.s1[i], c.s2[i], c.s3[i]]
        for (slot in 0 until 4) {
            val j = neighbours[slot]
            if (j < 0 || stiffs[slot] == 0f || rests[slot] <= 0f) continue
            val dx = (s.x[i] - s.x[j]).toDouble()
            val dy = (s.y[i] - s.y[j]).toDouble()
            val dz = (s.z[i] - s.z[j]).toDouble()
            val length = sqrt(dx * dx + dy * dy + dz * dz)
            worst = maxOf(worst, abs(length - rests[slot]) / rests[slot])
        }
    }
    return worst
}
:::endfold
// The rung that settles, and the next one up, traced frame by frame. Once a trace stops being
// finite it stops: there is nothing after that to plot.
val watched = [60f to 16, 100f to 16, 150f to 16]
val traces = watched.map { (k, iterations) ->
    val cloth = sheet(k)
    val trace = mutableListOf<Number>()
    var diedAt = -1
    var warnedAt = -1
    for (frame in 1..400) {
        cloth.step(dt = 1f / 60f, damping = 0.99f, gravity = 2f, iterations = iterations)
        val now = strain(cloth)
        if (!now.isFinite()) {
            diedAt = frame
            break
        }
        // 100 % strain — a spring at twice its rest length — is the point of no return here.
        if (warnedAt < 0 && now > 1.0) warnedAt = frame
        trace += log10(maxOf(now, 1e-4))
    }
    Triple("${k.toInt()} x $iterations", trace, if (diedAt > 0) warnedAt to diedAt else null)
}

// The headline goes in the title rather than in a series label, so the legend stays narrow and the
// plot keeps the width.
val blewUp = traces.first { it.third != null }
val (past100, nan) = blewUp.third!!
:::fold plot the three traces
showSignals(
    *traces.map { (label, trace, _) -> label to trace.toList() }.toTypedArray(),
    channel = "main",
    title = "Peak strain per frame — ${blewUp.first}: 100 % at $past100, NaN at $nan",
    xTitle = "frame",
    yTitle = "log10(peak strain)",
)
:::endfold
```

![A line plot of the worst strain in the sheet over four hundred frames for three settings, on a base-ten logarithmic scale. Two traces run flat just below zero for the whole four hundred frames. The third leaves them at around frame eighty and climbs almost vertically off the top of the plot, ending part way across.](assets/physics/divergence.png)

Two of the three settle and stay flat for the whole run. The third leaves them, and the title gives
the frame where it passes 100 % strain and the frame where its coordinates become `NaN`: about a
second at 60 fps between visibly wrong and gone. Once it is past 100 % it never comes back.

The middle trace, `100 × 16`, settles, so the ceiling at this `dt` lies between its product and the
top one's. Do not carry that number to another scene: a smaller or lighter sheet takes more.

Watch the peak strain rather than the picture. The measurement is the short `strain` function folded
into the block above. It is cheap, and it goes wrong long before the drawing does.

!!! warning "Stability goes as `stiffness × iterations × dt²`"
    All the numbers on this page are at `dt = 1/60`. Run the same settings at `dt = 1/30` and you
    have multiplied the term that decides stability by four. This is the main reason [the frames
    page](animation_time_model.md#a-physics-system-in-the-loop) argues for handing the solver a
    *fixed* `dt` rather than the wall-clock time since the last frame: a `dt` that jitters with the
    frame rate is a stiffness that jitters with the frame rate.

---

## Curvature

Distance constraints alone give you a net, not a fabric. Nothing in them resists *bending*: a sheet
can fold to a crease and every spring is still at rest length. `Cloth` adds an optional curvature
force: each interior particle is pulled toward the mean of its four axis neighbours, which flattens
the sheet and takes the kink out of the festoons.

It is registered as **one bulk pass over the whole patch**, in `SimdVerlet.bulkForces`, rather than as
a force generator per particle: the per-particle path would charge `width × height` coroutine
resumes every frame for what is a single scalar sweep. `cloth.curvatureStrength = 0f` switches it off
live without unregistering anything.

`curvatureStrength` accumulates into the same `ax/ay/az` the constraint solve does, so its scale is
the springs', and it defaults to a third of `stiffness`: 20 for the sheet below.

```diffstatic_runner {data-lang=kotlin screenshot="assets/physics/curvature.png" wait="5.0" capture="box" open-outputs="true" w="1180" h="720" padding="14" name="physics-curvature"}
:::static
import afield.simulation.physics.*

:::fold the sheet, now with a curvature strength, and the same ruler
fun sheet(curvature: Float) =
    SimdVerlet(SimdVerlet.State3.empty())
        .addCloth(
            width = 20,
            height = 10,
            spacing = 0.5f,
            stiffness = 60f,
            curvatureStrength = curvature,
            pinned = { col, row -> row == 0 && col % 4 == 0 },
        )

fun apart(a: Cloth, b: Cloth): Double {
    var worst = 0.0
    for (k in 0 until a.count) {
        val i = a.base + k
        val j = b.base + k
        val dx = (a.sim.state.x[i] - b.sim.state.x[j]).toDouble()
        val dy = (a.sim.state.y[i] - b.sim.state.y[j]).toDouble()
        val dz = (a.sim.state.z[i] - b.sim.state.z[j]).toDouble()
        worst = maxOf(worst, sqrt(dx * dx + dy * dy + dz * dz))
    }
    return worst
}

// Frame every panel identically, on a window that just contains all of them — so the panels are
// comparable AND none of them is mostly empty. cellHeight then follows the window's aspect.
fun fit(cloths: List<Cloth>, pad: Double = 0.5): Rect {
    var x0 = Double.MAX_VALUE
    var y0 = Double.MAX_VALUE
    var x1 = -Double.MAX_VALUE
    var y1 = -Double.MAX_VALUE
    for (c in cloths) for (i in c.base until c.end) {
        x0 = minOf(x0, c.sim.state.x[i].toDouble())
        x1 = maxOf(x1, c.sim.state.x[i].toDouble())
        y0 = minOf(y0, c.sim.state.y[i].toDouble())
        y1 = maxOf(y1, c.sim.state.y[i].toDouble())
    }
    return Rect(x0 - pad, y0 - pad, (x1 - x0) + 2 * pad, (y1 - y0) + 2 * pad)
}
:::endfold
// Off, a weak 0.05, the default at this stiffness (60 / 3 = 20), and 100. Everything else is identical.
val strengths = [0f, 0.05f, 20f, 100f]
val cloths = strengths.map { sheet(it) }

repeat(300) { cloths.forEach { it.step(dt = 1f / 60f, damping = 0.99f, gravity = 2f, iterations = 16) } }

// Measured against the sheet with no curvature force at all.
val gaps = cloths.map { apart(it, cloths.first()) }
:::fold draw the four
val window = fit(cloths)
showPlaneGrid(
    *strengths
        .mapIndexed { n, strength ->
            val label = if (strength == 0f) "curvature off" else "curvatureStrength = $strength"
            "$label\nfurthest particle from the sheet with none: ${"%.3g".format(gaps[n])} world units" to
                cloths[n].sim.debugLines()
        }
        .toTypedArray(),
    columns = 2,
    cellWidth = 470,
    cellHeight = (470 * window.h / window.w).toInt(),
    window = window,
)
:::endfold
```

![Four panels of the same hanging cloth at stiffness sixty and sixteen iterations, with curvature strength off, at 0.05, at the default of 20 and at 100; each caption reports how far the furthest particle sits from the corresponding particle of the sheet with no curvature force.](assets/physics/curvature.png)

At `stiffness × iterations = 960`, `0.05` barely moves the sheet: the caption's distance is a tiny
fraction of one grid spacing. The default of `20` and `100` move it visibly, giving a flatter sheet
with shallower festoons.

---

## `Cloth`

`sim.addCloth(width, height, ...)` appends a grid patch to a simulation **that may already contain
other particles**, wires the four slots, pins what `pinned` selects, registers the curvature pass, and
hands back a handle that speaks grid coordinates: `cloth[col, row]` is a particle index, `position`,
`pin`, `teleport`, `grabNearest` and `lines()` all address the grid rather than the flat arrays.

A cloth can take its steps two ways. The default `step` uses the Verlet constraint solver.
It shares the simulation with any other particles, projects the constraints back to length
`iterations` times per step and pushes the sheet clear of colliders afterwards. This is the
cheaper choice. `cloth.useImplicit(colliders...)` switches the same cloth to implicit Euler, where
each step minimises one energy holding the springs, the colliders and friction, and how far the
step is from converged can be read off as a number. Choose it when a sheet must drape on a
surface and stay there without sliding off. It costs more per step and moves only the cloth's own
particles while it is on.
[A `Cloth` stepped by implicit Euler](#a-cloth-stepped-by-implicit-euler) shows the switch, after
[Implicit cloth](#implicit-cloth-one-step-as-a-minimisation) explains the energy and its solvers.

Three rules follow from that shape.

**One constraint set per simulation, not per cloth.** The solver walks `0 until state.size` and
indexes the slot arrays by *particle* index, so a set cannot cover only part of a simulation. A cloth
adopts `sim.constraints4` if there already is one and otherwise publishes the one it creates. Two
cloths in one simulation therefore share a single set, and `sim.step(dt, damping, gravity,
iterations)` solves it.

**`cloth.step(...)` steps the whole simulation.** It is a convenience for the common case where the
cloth *is* the simulation. With other systems in the same [`SimdVerlet`](reference/simulation.md#simdverlet-kt-simdverlet), drive it yourself.

**A cloth is a contiguous index range.** Its particles are `[base, base + count)`, and both the
slots and the curvature sweep are written in those terms. Appending particles after a cloth is fine;
`queueRemove` refuses a particle inside or below one, since removing it would renumber the cloth.

Dragging goes through `grabNearest`, which installs a **PID position controller** on the nearest
particle rather than teleporting it. The difference matters: a teleport moves one particle out of the
sheet and lets the solve fight it back, while a controller pulls *through* the constraint solve, so
the sheet follows the hand instead of snapping at it.

Here two copies of the same hanging sheet have their bottom-centre corner carried four units to the
right over thirty steps (the orange line is the hand's path). One is teleported each step and one is
held by `grabNearest`:

```diffstatic_runner {data-lang=kotlin screenshot="assets/physics/cloth_grab.png" embed=true wait="4.0" capture="box" open-outputs="true" w="1080" h="560" padding="14" name="physics-cloth-grab" alt="Two panels of the same pinned cloth after its bottom-centre corner has been carried right along an orange line. On the left, teleported, a fan of long stretched constraints runs from the middle of the sheet to the corner. On the right, grabbed, the grid stays even and the corner region folds after the hand."}
import afield.simulation.physics.*

fun sheet() =
    SimdVerlet(SimdVerlet.State3.empty())
        .addCloth(
            width = 20,
            height = 12,
            spacing = 0.5f,
            stiffness = 60f,
            pinned = { col, row -> row == 0 && col % 4 == 0 },
        )

val snapped = sheet()
val followed = sheet()
repeat(120) {
    snapped.step(dt = 1f / 60f, damping = 0.99f, gravity = 2f, iterations = 16)
    followed.step(dt = 1f / 60f, damping = 0.99f, gravity = 2f, iterations = 16)
}

// The bottom-centre corner of each sheet, and a hand that carries it 4 units right over 30 steps.
val start = followed.position(10, 11)
followed.grabNearest(start.x(), start.y(), start.z())
val hand = FLine()
repeat(30) { k ->
    val target = vec(start.x() + 4.0 * (k + 1) / 30, start.y().toDouble(), start.z().toDouble())
    hand.lineTo(target.x, target.y)
    snapped.teleport(10, 11, target)
    followed.moveGrabbed(target.x.toFloat(), target.y.toFloat(), target.z.toFloat())
    snapped.step(dt = 1f / 60f, damping = 0.99f, gravity = 2f, iterations = 16)
    followed.step(dt = 1f / 60f, damping = 0.99f, gravity = 2f, iterations = 16)
}

fun drawn(c: Cloth) = c.lines().onEach {
    it.color = vec(0.74, 0.82, 0.94, 0.8)
    it.thickness = 1.2
} +
        hand.also {
            it.color = vec(1.0, 0.55, 0.2, 1.0)
            it.thickness = 2.0
        }
showPlaneGrid(
    "teleport: the corner is moved out of the sheet each step" to drawn(snapped),
    "grabNearest: a PID controller pulls the corner through the solve" to drawn(followed),
    columns = 2,
    cellWidth = 480,
)
```

---

## `Strand`

To hang a rope in a particle simulation, use `sim.addStrand(count, spacing, stiffness)`. It
appends a chain of `count` particles, and can share a simulation with a cloth. The returned rope
gives you access to individual nodes: `rope[node]` is a particle index, and `position`, `pin`,
`teleport` and `lines()` all take a node. The rope shares the simulation's one constraint set, and
`rope.step(...)` steps the whole simulation, just as `cloth.step(...)` does.

Here are three ropes of 24 nodes, each pinned at its left end, held level and let go, played at a
quarter of real speed. They are identical except for `bendStiffness`:

```diffstatic_runner {data-lang=kotlin video="assets/physics/strand_swing.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="12" fps="24" timeout="300" w="1140" h="420" embed=true name="physics-strand-swing" alt="Three ropes side by side, each pinned at its left end, held level and then released in slow motion. Each falls as a bend running down its length, swings under the pin and up the far side, and whips back into a U; the rope with bendStiffness 0 comes back kinked at its tip, the ropes at 0.5 and 1 keep a smooth curve."}
:::static
import afield.simulation.physics.*

// Three ropes, the same but for bendStiffness, each pinned at its left end and held level.
val bends = [0f, 0.5f, 1f]
val ropes = bends.map { bend ->
    SimdVerlet(SimdVerlet.State3.empty())
        .addStrand(count = 24, spacing = 0.1f, stiffness = 150f, bendStiffness = bend)
        .also { it.pin(0) }
}

// Hold them level for a moment, then let go and play the fall at a quarter of real speed:
// fixed 1/60 s steps, as many as the slowed clock asks for.
val hold = 1.5
val slowMotion = 4.0
val clock = AnimationClock.nowSeconds()
var simulated = 0.0
loop {
    val now = (AnimationClock.nowSeconds() - clock - hold).coerceAtLeast(0.0) / slowMotion
    var catchUp = 0
    while (simulated < now && catchUp++ < 4) {
        ropes.forEach { it.step(dt = 1f / 60f, damping = 0.998f, gravity = 9.8f, iterations = 16) }
        simulated += 1.0 / 60.0
    }
    simulated = maxOf(simulated, now - 0.1)

    showPlaneGrid(
        *ropes
            .mapIndexed { n, rope ->
                "bendStiffness = ${bends[n]}\nt = ${simulated.f2} s · mean joint angle ${rope.meanKinkDegrees().f1}°" to
                    rope.lines().onEach { it.thickness = 2.5 }
            }
            .toTypedArray(),
        columns = 3,
        cellWidth = 340,
        cellHeight = 230,
        window = Rect(-2.6, -0.9, 5.2, 3.5),
    )
}
```

For most of the fall the three are hard to tell apart: a falling rope is barely bent, and the bending constraint has little work to do. The difference comes when the swing carries the rope up
past the pin and its free end whips back on itself. The limp rope comes back kinked, its mean joint
over 25°, while the stiffer two keep one smooth curve, under 10°.

### How tightly a rope folds

`bendStiffness`, from `0` to `1`, straightens the rope by moving each interior node toward the
midpoint of its two neighbours. It is the one-dimensional case of the cloth's
[curvature](#curvature), but it is a position projection rather than a force: a force strong enough
to hold a rope straight would sit past the `stiffness × iterations` ceiling and make the rope
thrash. Projecting the node’s position avoids that stability ceiling. Each correction takes out
the motion that went into the fold without restoring it as elastic energy: a stiff rope
resists bending, but it does not spring back from a bend the way a steel wire would.

What it controls is how tightly the rope can fold. A rope hanging under its own weight is already
straight, so to see it the rope has to be in compression. Here are four ropes 7.9 long, identical
but for `bendStiffness`, dropped end-first onto a floor and seen from above once they have landed.
Each has to fold to find room on the floor:

```diffstatic_runner {data-lang=kotlin screenshot="assets/physics/strand_fold.png" wait="5.0" capture="box" open-outputs="true" w="900" h="980" padding="14" name="physics-strand-fold"}
:::static
import afield.simulation.physics.*
import kotlin.math.*

// The same 80-node rope at four bend stiffnesses, hung straight up above a floor and let fall.
val bends = [0f, 0.2f, 0.5f, 1f]
val ropes = bends.map { bend ->
    val sim = SimdVerlet(SimdVerlet.State3.empty())
    val rope = sim.addStrand(
        count = 80,
        spacing = 0.1f,
        stiffness = 150f,
        bendStiffness = bend,
        // A rope that is very nearly straight: the floor finds the small kinks and folds them.
        position = { n -> vec(0.01f * sin(n * 1.7f), 1f - 0.1f * n, 0.01f * cos(n * 2.3f)) },
    )
    // The floor is at y = 1 (y grows down). Colliders added after the rope run after its bending
    // pass, so the floor has the last word.
    sim.addColliders(PlaneCollider(0f, -1f, 0f, offset = -1f).also { it.friction = 0.6f })
    rope
}

repeat(600) { ropes.forEach { it.step(dt = 1f / 60f, damping = 0.99f, gravity = 9.8f, iterations = 16) } }

:::fold the sharpest joint, and the view from above
fun sharpest(rope: Strand): Double = (1 until rope.count - 1).maxOf { n ->
    val a = rope.position(n - 1)
    val b = rope.position(n)
    val c = rope.position(n + 1)
    val u = vec(b.x - a.x, b.y - a.y, b.z - a.z)
    val v = vec(c.x - b.x, c.y - b.y, c.z - b.z)
    Math.toDegrees(acos(((u dot v) / (u.length() * v.length())).coerceIn(-1f, 1f)).toDouble())
}

// Looking down on the floor: x across, z up the page.
fun fromAbove(rope: Strand) = FLine().also {
    for (n in 0 until rope.count) {
        val p = rope.position(n)
        if (n == 0) it.moveTo(p.x, p.z) else it.lineTo(p.x, p.z)
    }
    it.thickness = 2.0
}
:::endfold
showPlaneGrid(
    *ropes
        .mapIndexed { n, rope ->
            "bendStiffness = ${bends[n]}\nmean joint angle ${rope.meanKinkDegrees().f1}° · sharpest ${sharpest(rope).f1}°" to
                listOf(fromAbove(rope))
        }
        .toTypedArray(),
    columns = 2,
    cellWidth = 400,
    cellHeight = 400,
    window = Rect(-1.0, -1.0, 2.0, 2.0),
)
```

![Four ropes seen from above after falling onto a floor. With bendStiffness 0 the rope lies in a starburst of straight segments folded back on themselves; at 0.2 it is a tight ball, at 0.5 a cluster of small loops, and at 1 a few wide coils.](assets/physics/strand_fold.png)

With no bending at all, nothing stops a joint folding flat, and the limp rope lands as a starburst
of segments laid back along each other, its mean joint near 143°. A little `bendStiffness` is
enough to stop that: at `0.2` the rope gathers into a tight ball, and from there each step up opens
the loops wider and lowers both the mean joint and the sharpest one.

For the same reason, `bendStiffness` does almost nothing to a rope held out level from one end, a
cantilever: the three-node stencil cannot supply the moment at the root that holding it out needs.
For a rod, add distance constraints across the gaps, from each node to the node two along.

### Tying a rope to things

Use `rope.attachTo(particle, node)` to tie a rope to a particle with a distance constraint. Each
rope node uses constraint slots 0 and 1 for its two neighbours, leaving slots 2 and 3 free. The
knot needs one free slot on either side. The other side can be a cloth corner,
which has two slots free, or a cloth edge, which has one, or another rope, or any particle with a
slot to spare. A cloth's interior nodes have all four slots spent on their neighbours, and
`attachTo` reports an error naming the particle if you try to tie a rope there. The
rest length defaults to the distance at the moment of tying, so the knot starts without an extra pull.

Because the knot is an ordinary constraint, everything else in the simulation already understands
it: the solver pulls the cloth through it, the colliders push it out of the world, and
[`Tearing`](#also-in-the-box) can break it like any other edge. Here a weighted rope, tied to the
bottom corner of a hanging sheet, is let go level and swings:

```diffstatic_runner {data-lang=kotlin video="assets/physics/strand_tied.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="12" fps="24" timeout="300" w="760" h="720" embed=true name="physics-strand-tied" alt="A hanging sheet, pinned at three points along its top edge, with an orange rope tied to its free bottom-right corner. The rope swings down from level and back, dragging the corner after it, and comes to rest hanging straight down from a corner pulled out into a long tail."}
:::static
import afield.simulation.physics.*

val sim = SimdVerlet(SimdVerlet.State3.empty())
val sheet = sim.addCloth(
    width = 13,
    height = 10,
    spacing = 0.25f,
    stiffness = 60f,
    pinned = { col, row -> row == 0 && col <= 8 && col % 4 == 0 }, // the right of the top edge is free
)

// A rope laid out level from the sheet's bottom-right corner, tied to it, with a weight on its end.
val corner = sheet.position(12, 9)
val rope = sim.addStrand(
    count = 14,
    spacing = 0.15f,
    stiffness = 150f,
    bendStiffness = 0.3f,
    position = { n -> vec(corner.x + 0.15f * (n + 1), corner.y, 0f) },
)
rope.attachTo(sheet[12, 9], node = 0)
sim.state.invMass!![rope[13]] = 1f / 4f // a mass of 4 on the end

val clock = AnimationClock.nowSeconds()
var shown = 0.0
loop {
    val now = AnimationClock.nowSeconds() - clock
    var catchUp = 0
    while (shown < now && catchUp++ < 4) {
        // One simulation: stepping the rope steps the sheet too.
        rope.step(dt = 1f / 60f, damping = 0.995f, gravity = 3f, iterations = 16)
        shown += 1.0 / 60.0
    }
    shown = maxOf(shown, now - 0.1)

    // The rope drawn from the corner it is tied to, so the knot shows.
    val tied = FLine().moveTo(sheet.position(12, 9))
    for (n in 0 until rope.count) tied.lineTo(rope.position(n))
    tied.color = vec(1.0, 0.55, 0.2, 1.0)
    tied.thickness = 2.5

    showPlane(
        sheet.lines().onEach { it.color = vec(0.74, 0.82, 0.94, 0.8) } + tied,
        window = Rect(-0.5, -0.5, 6.0, 5.4),
        width = 720,
        height = 648,
        title = "a weighted rope tied to a sheet's corner",
        caption = "t = ${shown.f1} s",
    )
}
```

The rope swings down from level and back under the sheet, and the sheet follows it: the free side
folds in, the knot pulls the corner after the weight, and once the swinging dies away the rope
hangs straight from a corner drawn out into a long tail. A weight of 4 on one corner is more than a
sheet of this `stiffness` can carry without stretching, which is what a loose-knit sheet would do
too.

The [`simdverlet_world`](agent_transcripts.md#simdverlet_world) document ties a rope into a sheet
with tearing, wind and colliders all running, and the knot is among the edges that tear.

To hang a solid thing from a rope, or have the rope catch one, go to
[Ropes and cloth that push back](#ropes-and-cloth-that-push-back).

### How long a rope can be

A rope needs more of the solver than a cloth does. In a cloth the load spreads across a pinned
row; in a rope every segment carries everything below it, so the top segment of an `n`-node rope
hanging from one end stretches by about `(n − 1)·g / (stiffness · iterations · spacing)` of its
length. At `dt = 1/60` and `stiffness × iterations = 1600`, a 16-node rope of spacing 0.12 under
`g = 9.8` stretches its top segment by about 70%, a 32-node one by about 150%, and a 64-node one by
over 300%. Turning `stiffness × iterations` up helps in proportion, but only to the solver's
stability ceiling: at 3600 the 64-node rope no longer settles. For a long rope that stays near its
length, use fewer, longer segments. For a given rope length the stretch falls with the square of
the spacing.

## Ropes and cloth that push back

A rope can catch a falling crate, sag under it and hold it up. A `SimdVerletDyn4jBridge` steps a
particle simulation and a [`Dyn4jScene`](reference/simulation.md#dyn4jscene-kt-dyn4jscene) of rigid
bodies together, so that each pushes on the other. Here crates and balls fall into a rope hung between
two nails:

```diffstatic_runner {data-lang=kotlin video="assets/physics/rope_hammock.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="10" fps="24" timeout="300" w="760" h="600" embed=true name="physics-rope-hammock" alt="An orange rope hung slack between two points. Coloured outlined crates and balls fall into it one after another, the rope kinking and swaying at each landing, until nine of them lie heaped in a hammock pulled down to fit them."}
import afield.simulation.physics.*

val sim = SimdVerlet(SimdVerlet.State3.empty())
val scene = Dyn4jScene()
val bridge = SimdVerletDyn4jBridge(sim, scene)

// A rope hung between two nails, with some slack in it. Things land on every node of it. It is laid out
// along an arc with its nodes a spacing apart, so that it starts neither stretched nor squashed.
val hammock = sim.addStrand(
    count = 41,
    spacing = 0.2f,
    stiffness = 2880f,
    mass = 0.1f,
    position = { n -> vec(4.5 * sin((n - 20) * 0.0444), 4.5 * cos((n - 20) * 0.0444) - 2.84, 0) },
    pinned = { it == 0 || it == 40 },
)
bridge.nominate(hammock)

// Crates and balls, each drawn about the origin, and the handle of the body it is.
val dropped = ArrayList<Pair<DynBodyHandle, FLine>>()

fun drop(x: Double, size: Double) {
    val round = dropped.size % 2 == 1
    val shape = if (round) DynShapeDef.Circle(size / 2) else DynShapeDef.Box(size, size)
    val line =
        if (round) FLine().circle(0, 0, size / 2).moveTo(0, 0).lineTo(size / 2, 0)
        else FLine().rect(-size / 2, -size / 2, size, size)
    line.color = okhsl(dropped.size * 67.0, 0.8, 0.7, 1.0)
    line.thickness = 2.5
    dropped +=
        scene.addBody(
            DynBodyDef(
                DynBodyKind.DYNAMIC,
                shape,
                x = x,
                y = -4.5,
                density = 2.0,
                linearDamping = 1.0,
                angularDamping = 1.0,
            ),
        ) to line
}

var frame = 0
var shown = 0.0
val clock = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds() - clock
    var catchUp = 0
    while (shown < now && catchUp++ < 4) {
        if (frame % 50 == 0 && dropped.size < 9) drop(1.6 * sin(frame * 0.7), 0.6 + 0.5 * abs(sin(frame * 1.3)))
        repeat(4) { bridge.step(dt = 1f / 240f, damping = 0.995f, gravity = 9.8f, iterations = 1) }
        frame++
        shown += 1.0 / 60
    }
    shown = maxOf(shown, now - 0.1)

    val bodies = dropped.map { (body, line) ->
        val now = scene.getBodyState(body)!!
        line * Quat().rotateZ(now.angleRad.f) + now.position
    }
    val rope = hammock.lines().onEach {
        it.color = vec(1.0, 0.55, 0.2, 1.0)
        it.thickness = 3.0
    }
    showPlane(bodies + rope, window = Rect(-4.2, -3.4, 8.4, 6.4), width = 720, height = 549)
}
```

`bridge.nominate(hammock)` puts every node of the rope among the rigid bodies as a small circle. The
circles are half a `spacing` in radius, so neighbours touch, and those of one rope or one cloth pass
through each other. For a smaller or larger one, or to nominate only some of the nodes, give it a
particle index and a [`BulletSpec`](reference/simulation.md#simdverletdyn4jbridge-kt-bulletspec):
`bridge.nominate(hammock[3], BulletSpec(radius = 0.05f))`.

[`bridge.step`](reference/simulation.md#simdverletdyn4jbridge-kt--simdverletdyn4jbridge--step) takes the
same arguments as `rope.step`, and everything else in the simulation goes on working: colliders, wind,
tearing, `bendStiffness`. Gravity makes everything fall at the same rate, whatever its mass. Everything
happens in the x/y plane.

### Hanging things from a rope

[`bridge.attach(particle, body)`](reference/simulation.md#simdverletdyn4jbridge-kt--simdverletdyn4jbridge--attach)
ties a particle to a rigid body, as [`attachTo`](#tying-a-rope-to-things) ties it to another particle.
The knot is where the particle is, or at a point on the body that you give as `at`. `attach` returns
the knot, so you can read its `tension` or `untie()` it.

This plank hangs from two ropes. Every two seconds a heavier crate is set down on it, and the caption
compares what the two knots carry with the weight of everything hung from them. `addTearing` makes the ropes
breakable, and in the end one of them breaks, and then the other:

```diffstatic_runner {data-lang=kotlin video="assets/physics/hanging_plank.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="13" fps="24" timeout="300" w="720" h="720" embed=true name="physics-hanging-plank" alt="A plank hangs level from two orange ropes. Coloured crates are set down on it one by one, the plank dipping a little under each, while the caption shows the two knots together reading close to the weight. Then one rope snaps and the plank swings down on the other, spilling the crates."}
import afield.simulation.physics.*

class Swing {
    val sim = SimdVerlet(SimdVerlet.State3.empty())
    val scene = Dyn4jScene()
    val bridge = SimdVerletDyn4jBridge(sim, scene)

    val plank = FLine().rect(-2, -0.12, 4, 0.24)
    val swing = scene.addBody(
        DynBodyDef(
            DynBodyKind.DYNAMIC,
            DynShapeDef.Box(4.0, 0.24),
            y = 1.12,
            density = 4.0,
            linearDamping = 0.3,
            angularDamping = 0.3,
        ),
    )

    // Two ropes nailed up above. The last node of each is at the plank's top edge, and is tied there.
    val ropes =
        [-1.8, 1.8].map { x ->
            sim.addStrand(
                count = 21,
                spacing = 0.2f,
                stiffness = 11520f,
                mass = 0.1f,
                position = { n -> vec(x, -3 + n * 0.2, 0) },
                pinned = { it == 0 },
            )
        }
    val knots = ropes.map { rope ->
        bridge.nominate(rope) // so that crates cannot slip out past a rope
        bridge.attach(rope[20], swing)
    }

    init {
        // A rope breaks where it is stretched by more than this.
        sim.addTearing(threshold = 0.08f)
    }

    val crates = ArrayList<Pair<DynBodyHandle, FLine>>()

    // The weight of the plank and of every crate so far, to compare with what the knots carry.
    var weight = 4.0 * 0.24 * 4.0 * 9.8

    // Sets a crate down from just above: left, right, then in between, then on top.
    fun add() {
        val size = 0.5 + 0.06 * crates.size
        val line = FLine().rect(-size / 2, -size / 2, size, size)
        line.color = okhsl(crates.size * 40.0, 0.8, 0.7, 1.0)
        line.thickness = 2.5
        val x = [-1.25, 1.25, -0.42, 0.42, -0.8, 0.8][crates.size % 6]
        val y = if (crates.size < 4) 0.35 else -0.45
        weight += size * size * 12.0 * 9.8
        crates +=
            scene.addBody(
                DynBodyDef(
                    DynBodyKind.DYNAMIC,
                    DynShapeDef.Box(size, size),
                    x = x,
                    y = y,
                    density = 12.0,
                    linearDamping = 0.3,
                ),
            ) to line
    }

    // What the two knots carried at each of the last 240 steps, which is half a second.
    val readings = ArrayList<List<Double>>()

    fun step() {
        bridge.step(dt = 1f / 480f, damping = 0.999f, gravity = 9.8f, iterations = 1)
        readings += knots.map { it.tension }
        if (readings.size > 240) readings.removeAt(0)
    }

    fun carried(knot: Int) = readings.map { it[knot] }.average()

    fun lines(): List<FLine> {
        val bodies =
            (crates + (swing to plank)).map { (body, line) ->
                val now = scene.getBodyState(body)!!
                line * Quat().rotateZ(now.angleRad.f) + now.position
            }
        // The simulation's own constraints, so that a break shows.
        return bodies + sim.debugLines(points = false, edgeColor = vec(1.0, 0.55, 0.2, 1.0), thickness = 3.0)
    }
}

var world = Swing()
var frame = 0
var shown = 0.0
var brokenAt = 0
val clock = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds() - clock
    var catchUp = 0
    while (shown < now && catchUp++ < 4) {
        // A crate every two seconds, each heavier than the last, until something gives. Then start again.
        if (world.sim.liveEdgeCount() == 40) {
            if (frame % 120 == 90) world.add()
            brokenAt = frame
        } else if (frame > brokenAt + 180) {
            world = Swing()
        }
        repeat(8) { world.step() }
        frame++
        shown += 1.0 / 60
    }
    shown = maxOf(shown, now - 0.1)

    val left = world.carried(0)
    val right = world.carried(1)
    showPlane(
        world.lines(),
        window = Rect(-3.4, -3.3, 6.8, 6.8),
        width = 640,
        height = 640,
        caption =
            "left knot ${left.f0} · right knot ${right.f0} · together ${(left + right).f0} · weight ${world.weight.f0}",
    )
}
```

The two numbers are averages over the last half second. `tension` is the force in the last step alone,
and while a crate is landing that goes well above the weight and well below it. A second later the two knots
together read the weight, and the one nearer the load reads more. A crate that leans on a rope hangs partly
from the rope, and then the knots carry less.

### Tearing a sheet

A cloth works the same way. This one is seen face on and held at both sides. It catches a ball of mass 2, and
a ball of mass 30 goes through it. The slider sets the second ball's mass; the sheet holds one of 5:

```diffstatic_runner {data-lang=kotlin video="assets/physics/torn_sheet.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="13" fps="24" timeout="300" w="720" h="780" embed=true name="physics-torn-sheet" alt="A blue grid of cloth held along its left and right edges dips under a light orange ball, which bounces once and comes to rest on it. The ball is replaced by a heavy one, which drives the sheet down into a deep V, rips it from its edges and falls through, leaving rags hanging at the sides."}
import afield.simulation.physics.*

val radius = 0.55
var mass = 30.0

class Net {
    val sim = SimdVerlet(SimdVerlet.State3.empty())
    val scene = Dyn4jScene()
    // Less than the usual 0.1, so that a light ball still bounces.
    val bridge = SimdVerletDyn4jBridge(sim, scene).apply { stretchDamping = 0.03f }

    // A sheet seen face on, nailed down both sides. Every node of it is solid.
    val sheet = sim.addCloth(
        width = 27,
        height = 12,
        spacing = 0.25f,
        stiffness = 1920f,
        mass = 0.1f,
        curvatureStrength = 0f,
        position = { col, row -> vec(-3.25 + col * 0.25, row * 0.25, 0) },
        pinned = { col, _ -> col == 0 || col == 26 },
    )
    var ball: DynBodyHandle? = null

    init {
        bridge.nominate(sheet)
        sheet.enableTearing(threshold = 0.2f)
    }

    fun drop(mass: Double) {
        ball?.let { scene.removeBody(it) }
        ball = scene.addBody(
            DynBodyDef(
                DynBodyKind.DYNAMIC,
                DynShapeDef.Circle(radius),
                x = 0.3,
                y = -2.2,
                density = mass / (PI * radius * radius),
                linearDamping = 0.5,
                angularDamping = 0.5,
            ),
        )
    }

    fun lines(): List<FLine> {
        val now = scene.getBodyState(ball!!)!!
        val round =
            FLine().circle(0, 0, radius).moveTo(0, 0).lineTo(radius, 0) * Quat().rotateZ(now.angleRad.f) + now.position
        round.color = vec(1.0, 0.6, 0.25, 1.0)
        round.thickness = 3.0
        return sim.debugLines(points = false) + round
    }
}

var net = Net()
var frame = 0
var shown = 0.0
val clock = AnimationClock.nowSeconds()

controlGroup("second ball") {
    slider("mass", min = 1.0, max = 50.0, step = 1.0, initialValue = mass) { mass = it }
}

loop {
    val now = AnimationClock.nowSeconds() - clock
    var catchUp = 0
    while (shown <= now && catchUp++ < 4) {
        // A ball of mass 2 first, then the heavy one, then a new sheet.
        when (frame++ % 420) {
            0 -> {
                net = Net()
                net.drop(2.0)
            }
            180 -> net.drop(mass)
        }
        repeat(4) { net.bridge.step(dt = 1f / 240f, damping = 0.995f, gravity = 9.8f, iterations = 1) }
        shown += 1.0 / 60
    }
    shown = maxOf(shown, now - 0.1)

    showPlane(net.lines(), window = Rect(-3.6, -3.0, 7.2, 7.2), width = 640, height = 640)
}
```

### How heavy a load

A rope stretches under a load, and [its stiffness has a ceiling](#how-long-a-rope-can-be): `stiffness ×
iterations` has to stay below `mass / dt²`, where `mass` is one node's. Half of that is a good choice for
a rope, and a third for a cloth. The way to a stronger rope is a shorter step, with the stiffness raised to
match. This is how much a rope of nodes 0.2 apart stretches at half the ceiling, with a crate
hanging from it at rest:

| crate's mass / one node's | `dt = 1/60` | `dt = 1/240` | `dt = 1/480` |
| --- | --- | --- | --- |
| 10 | 27% | 1.7% | 0.4% |
| 100 | 270% | 17% | 4% |
| 1000 | 2700% | 170% | 43% |

Heavier nodes help as much as lighter crates do: only the ratio counts. The knot itself holds
steady at every ratio in the table. For things that land on a rope, stay in the part of the table where the
stretch is below about 100%; beyond it a load can bounce higher than it fell from.

When a rope must not stretch at all, tie both ends and then call
[`bridge.keepLength(rope)`](reference/simulation.md#simdverletdyn4jbridge-kt--simdverletdyn4jbridge--keeplength).
It joins whatever the two ends are tied to with a limit that does nothing while the rope is slack and takes the
load when it is taut, at any ratio of masses. Arrows in [a falling drawing](drawing_and_notation.md#arrows-as-ropes)
are ropes of this kind.

### Settling

Two kinds of damping act here, and they do different things. The `damping` argument of `step` is air: it slows
everything that moves, a falling rope too. `bridge.stretchDamping` is the friction inside the rope or cloth. It
acts only on how fast its nodes move apart or together, so a loaded rope stops bouncing but falls and swings as
freely as before. It is a time in seconds, `0.1f` unless you set it: more makes a leathery rope, less a livelier
one, and `0f` lets it ring. A rope or cloth with no rigid bodies has it too, as
[`sim.stretchDamping`](reference/simulation.md#simdverlet-kt--simdverlet--stretchdamping), which starts at zero.

Neither slows the rigid bodies themselves. A crate rocking in a hammock or a ball rolling on a sheet goes on for a
long time unless you give the body some `linearDamping` and `angularDamping`.

[fabric_and_rigid_bodies](agent_transcripts.md#fabric_and_rigid_bodies) has the three boxes, ready to open.

## `CosseratRod`

A `Strand` is a chain of particles, so it can stretch, swing and fold, but it has no twist and no
material: its stiffness is a solver setting, not a Young's modulus. `CosseratRod` is the elastic
rod. You give it a length, a radius and a material, and it bends, twists and stretches the way a
rod of that rubber or steel would, and it falls onto things, slides with friction, and can be
pulled into a curve by a cable.

The elastic rod is described by its **strain** along its length: curvature about each of two
axes, twist, stretch and, if you ask for them, two shears. Each of these is a smooth polynomial
along the rod. A rod with four strains at `degree = 4` has 16 numbers
in all. The shape is obtained by integrating these strains along the rod, using a fourth-order
Magnus step for each segment. A bend of a whole turn uses the same number of parameters as a
bend of a degree. This is the Geometric Variable Strain model, and the contact follows
*Contact Mechanics of Highly Deformable and Dynamic Robots via Strain-Based Modeling*
([arXiv:2612.15202](https://arxiv.org/abs/2612.15202), CC BY 4.0).

The two rods below run in real time at `h = 1/240`. On the left a soft rubber rod, free at both
ends, falls onto a ball and the ground. On the right a stiffer rod is clamped upright with a cable
down each side, and the two cables are shortened in turn:

```diffstatic_runner {data-lang=kotlin video="assets/physics/cosserat_rod.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="10" fps="24" timeout="300" w="1140" h="470" embed=true name="physics-cosserat-rod" alt="Left: a rubber rod falls tilted onto a ball, bends over it and comes to rest draped across it, one end on the ground. Right: an upright rod with a cable on each side curls left and then right as the cables are shortened in turn."}
:::static
import afield.simulation.physics.*

// A soft rod, free at both ends, dropped onto a ball and the ground.
val dropped = CosseratRod(
    length = 0.6, radius = 0.01, youngsModulus = 2e6, segments = 24, degree = 4, clamped = false,
    basePosition = vec(-0.25, 0.45, 0), baseDirection = vec(1, -0.25, 0),
)
dropped.obstacles += CosseratRod.Obstacle.ground()
dropped.obstacles += CosseratRod.Obstacle.ball(0.1, 0.12, 0, 0.12)
dropped.damping = 0.002

// An arm clamped upright, with a cable down each side.
val arm = CosseratRod(length = 0.4, radius = 0.01, youngsModulus = 1e7, segments = 20, degree = 4, baseDirection = vec(0, 1, 0))
val left = arm.addTendon(offsetY = 0.008)
val right = arm.addTendon(offsetY = -0.008)
arm.tendonStiffness = 1e6
arm.damping = 0.01

val ground = FLine().moveTo(-0.6, 0.0).lineTo(0.6, 0.0)
val ball = FLine().circle(0.1, 0.12, 0.12).also { it.color = vec(0.74, 0.82, 0.94, 0.8) }
val clock = AnimationClock.nowSeconds()
var simulated = 0.0
loop {
    val now = AnimationClock.nowSeconds() - clock
    var catchUp = 0
    while (simulated < now && catchUp++ < 8) {
        // Each cable is shortened in turn by up to 2 cm, half a cycle each.
        val s = sin(simulated * 1.6)
        left.targetLength = arm.length - 0.02 * maxOf(0.0, s)
        right.targetLength = arm.length - 0.02 * maxOf(0.0, -s)
        dropped.step()
        arm.step()
        simulated += dropped.h
    }
    simulated = maxOf(simulated, now - 0.1)

    val cables = listOf(left.line(), right.line()).onEach { it.color = vec(1.0, 0.55, 0.2, 1.0) }
    showPlaneGrid(
        "dropped onto a ball\nt = ${simulated.f2} s · kinetic energy ${(dropped.kineticEnergy() * 1000).f2} mJ" to
            listOf(ground, ball) + dropped.lines().onEach { it.thickness = 4.0 },
        "driven by two cables\nleft cable ${(left.length() * 100).f2} cm of ${(left.targetLength * 100).f2} cm" to
            listOf(ground) + arm.lines().onEach { it.thickness = 4.0 } + cables,
        columns = 2,
        cellWidth = 540,
        cellHeight = 360,
        window = Rect(-0.6, -0.05, 1.2, 0.8),
        yUp = true,
    )
}
```

The rod lands across the ball, bends over it, and settles draped across it with one end on the
ground, held by friction, its spheres sitting a tenth of a millimetre deep. The arm curls toward
whichever cable is short, because a cable only pulls: the slack one has nothing to do.

### Building a rod

The constructor lets you set the geometry, material and the kinds of deformation that the rod can undergo.

- `length`, `radius` (metres), `youngsModulus` (pascals), `poissonRatio` and `density` (kg/m³)
  set the section stiffnesses: bending `EI`, twist `GJ`, stretch `EA`.
- `modes` lists the strains that are free to change, from `Mode.TWIST`, `BEND_Y`, `BEND_Z`,
  `STRETCH`, `SHEAR_Y` and `SHEAR_Z`. The default is the first four. `degree` is the number of
  polynomials per mode: `1` is constant strain along the rod, and a hanging cantilever, whose
  curvature is quadratic, is exact from `3`.
- `segments` is how finely the shape is integrated and how many contact spheres the rod has
  (`segments + 1`, one at each node). It does not add unknowns.
- `clamped = true` holds the base still at `basePosition`, pointing along `baseDirection`; with
  `clamped = false` the base is free and the whole rod can fly.

`rod.step()` advances by `rod.h` seconds (default `1/240`) and `rod.advance(seconds)` by many steps.
`rod.solveStatic()` jumps a clamped rod straight to rest. `lines()` draws the centreline, and
`sectionTicks()` draws a short tick across each section so that twist shows. `tip()`,
`kineticEnergy()`, `potentialEnergy()` and `penetration()` are the readouts.

### Contact, friction and cables

`rod.obstacles` takes the same colliders a cloth does: `PlaneCollider`, `SphereCollider`,
`CapsuleCollider`, `BoxCollider`, `SdfCollider` (see [A `Cloth` stepped by implicit Euler](#a-cloth-stepped-by-implicit-euler)
and the reference for each). `Obstacle.ground(height)`, `Obstacle.ball(x, y, z, radius)` and
`Obstacle.plane(point, normal)` are shorthands for the commonest ones. Each node is a sphere of
the rod's radius, and a sphere that enters a collider, `margin` included, is pushed out by a
spring of `contactStiffness`. The default sinks a resting
node by `radius / 2000`. Raising it sinks less and costs nothing in stability, since every step is
solved implicitly. `friction` is a Coulomb coefficient; below a slip of `frictionSmoothing × h`
metres a step the rod creeps rather than sticks outright. `selfContact` (on by default) keeps
nodes further apart along the rod than their own size out of each other, so a curled rod does not
pass through itself.

The rod asks each collider how deep a sphere is inside it and which way is out, the same question
`ColliderPenalty` asks for an implicit cloth. Neither moves the collider or counts as one of its
`contacts`, so one list can serve both. The rod uses its own `friction`, not the collider's, and a
moving collider does not carry it. `StaircaseCollider` is solid toward +y, the direction
`SimdVerlet` gravity pulls, so it is a ceiling to a rod; build a rod's stairs from boxes.

Here a rod and a cloth fall onto one list of three colliders, a rail, a crate and the floor. The
rod drapes over the rail and comes to rest on the crate, and the cloth hangs over the rail:

```diffstatic_runner {data-lang=kotlin video="assets/physics/cosserat_rod_colliders.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="8" fps="24" timeout="300" w="760" h="560" embed=true name="physics-cosserat-rod-colliders" alt="An oblique view of an orange capsule rail and an orange box crate on a grey floor. A red rod falls across both, bends over the rail with one end hanging to the floor and comes to rest lying on the crate's lid, while a blue wireframe cloth falls onto the rail further along it and hangs down both sides."}
import afield.simulation.physics.*

// One list of colliders: a rail, a crate and the floor. The rod is kept out of them by the same
// read-only penetration query the implicit cloth's contact energy uses.
val rail = CapsuleCollider(-0.45f, 0.4f, -0.9f, -0.45f, 0.4f, 0.9f, radius = 0.08f)
val crate = BoxCollider(0.1f, 0f, -0.9f, 0.7f, 0.3f, 0.9f, inside = false)
val floor = PlaneCollider(0f, 1f, 0f, offset = 0f)
val world = [rail, crate, floor]

fun dropRod() = CosseratRod(
    length = 1.6,
    radius = 0.015,
    youngsModulus = 3e6,
    segments = 24,
    degree = 6,
    clamped = false,
    basePosition = vec(-1.0, 0.75, -0.5),
    baseDirection = vec(1, -0.12, 0),
).also {
    it.obstacles += world
    it.damping = 0.003
    it.h = 1.0 / 120 // this rod is long: at the default 1/240 s it cannot keep up with the clock
}

fun dropCloth(): Cloth {
    val sim = SimdVerlet(SimdVerlet.State3.empty())
    val c = sim.addCloth(
        width = 14,
        height = 14,
        spacing = 0.08f,
        position = { col, row -> vec(col * 0.08f - 1.0f, 0.9f, row * 0.08f - 0.05f) },
        pinned = { _, _ -> false },
    )
    c.useImplicit(*world.toTypedArray())
    return c
}

var rod = dropRod()
var cloth = dropCloth()
button("drop again") { down ->
    if (down) {
        rod = dropRod()
        cloth = dropCloth()
    }
}

// an oblique view: x to the right, y up, z receding up and to the right
fun sx(x: Double, z: Double) = x + 0.5 * z
fun sy(y: Double, z: Double) = y + 0.3 * z
fun seg(a: Vec3, b: Vec3, line: FLine) {
    line.moveTo(sx(a.x.toDouble(), a.z.toDouble()), sy(a.y.toDouble(), a.z.toDouble()))
    line.lineTo(sx(b.x.toDouble(), b.z.toDouble()), sy(b.y.toDouble(), b.z.toDouble()))
}

val scenery =
    FLine().also { g ->
        val corners = [vec(-1.4, 0, -1), vec(1, 0, -1), vec(1, 0, 1), vec(-1.4, 0, 1)]
        for (k in corners.indices) seg(corners[k], corners[(k + 1) % 4], g)
        g.color = vec(0.55, 0.55, 0.6, 1.0)
    }
val solids =
    FLine().also { g ->
        // the rail: its top and bottom lines and its two end circles
        for (dy in [-0.08, 0.08]) seg(vec(-0.45, 0.4 + dy, -0.9), vec(-0.45, 0.4 + dy, 0.9), g)
        fun rim(k: Int, z: Double) = vec(-0.45 + 0.08 * cos(2 * PI * k / 32), 0.4 + 0.08 * sin(2 * PI * k / 32), z)
        for (z in [-0.9, 0.9]) for (k in 0 until 32) seg(rim(k, z), rim(k + 1, z), g)
        // the crate's twelve edges
        for (y in [0.0, 0.3]) for (z in [-0.9, 0.9]) seg(vec(0.1, y, z), vec(0.7, y, z), g)
        for (x in [0.1, 0.7]) for (z in [-0.9, 0.9]) seg(vec(x, 0, z), vec(x, 0.3, z), g)
        for (x in [0.1, 0.7]) for (y in [0.0, 0.3]) seg(vec(x, y, -0.9), vec(x, y, 0.9), g)
        g.color = vec(1.0, 0.72, 0.28, 1.0)
        g.thickness = 1.5
    }

val clock = AnimationClock.nowSeconds()
var simulated = 0.0
var clothTime = 0.0
loop {
    val now = AnimationClock.nowSeconds() - clock
    var catchUp = 0
    while (simulated < now && catchUp++ < 4) {
        rod.step()
        simulated += rod.h
    }
    simulated = maxOf(simulated, now - 0.1)
    clothTime = maxOf(clothTime, simulated - 0.1) // after a pause, skip the missed time
    while (clothTime < simulated) {
        cloth.step(dt = 1f / 60f, damping = 1f, gravity = -9.8f, iterations = 12)
        clothTime += 1.0 / 60
    }

    val sheet = FLine()
    for (r in 0 until 14) for (c in 0 until 14) {
        if (c + 1 < 14) seg(cloth.position(c, r), cloth.position(c + 1, r), sheet)
        if (r + 1 < 14) seg(cloth.position(c, r), cloth.position(c, r + 1), sheet)
    }
    sheet.color = vec(0.35, 0.75, 1.0, 1.0)
    val strand = FLine()
    rod.centreline().zipWithNext().forEach { (a, b) -> seg(a, b, strand) }
    strand.color = vec(0.9, 0.3, 0.35, 1.0)
    strand.thickness = 4.0

    showPlane(
        [scenery, solids, sheet, strand],
        window = Rect(-1.55, -0.45, 2.85, 1.55),
        width = 720,
        height = 450,
        yUp = true,
        title = "a rod and a cloth on one collider list",
        caption =
            "t = ${simulated.f2} s · rod ${(rod.penetration() * 1000).f2} mm deep · cloth contact energy ${cloth.implicit!!.contactEnergy.f2}",
    )
}
```

`rod.addTendon(offsetY, offsetZ)` threads a cable through every cross-section at that offset from
the centreline. Set its `targetLength` below `length()` and the rod bends until the cable is that
long; `tendonStiffness` is how stiff the cable is.

### How well it matches a real rod

The unit tests check the rod against beam theory. A steel-stiff cantilever of 0.5 m sags under its
own weight to within 0.03% of the Euler–Bernoulli `wL⁴ / 8EI`. Halving `segments` multiplies the
shape error by 16, which is what fourth-order integration should do. A rod swinging freely never
gains energy in a step. It loses a little each step, at a rate proportional to `h`: 6% over half a
second at `h = 1/400` for a rod swinging seven times a second, 3% at `1/800`. Use `damping` for the
damping of the material and a smaller `h` when the swing has to last. A rod dropped on the ground
comes to rest with every sphere less than a thousandth of the radius deep.

??? aside "How a step is solved"
    A step is backward Euler written as a minimisation over the strain amplitudes, as
    [implicit cloth](#implicit-cloth-one-step-as-a-minimisation) does for particles: inertia of
    four mass points per section (placed so that they carry the disc's rotational inertia too),
    elastic energy `½ qᵀKq`, gravity, contact and friction penalties, and cable overrun. Gauss–Newton
    with a central-difference Jacobian and a backtracking line search solves it. Friction uses the
    normal forces of the previous solve and re-solves once with the new ones. The shape is
    integrated with a fourth-order Magnus step through the SE(3) exponential on each segment.
    Method from arXiv:2612.15202; no SoRoSim code is used.

---

## The debug view draws what the solver holds

`SimdVerlet.debugLines()` returns `FLine`s: one segment per live distance constraint, a dot per
particle, pinned particles in their own colour, and optional velocity whiskers. It draws the
*constraint set*, where `cloth.lines()` draws the *grid you asked for*.

Those are different pictures exactly when something is wrong. Below, one interior particle has had
one of its four slots re-pointed at a particle most of a sheet away, with the rest length measured
from the layout so that the constraint starts satisfied and never announces itself as a snap or a
crease.

```diffstatic_runner {data-lang=kotlin screenshot="assets/physics/debug_view.png" wait="5.0" capture="box" open-outputs="true" w="1080" h="900" padding="14" name="physics-debug-view"}
:::static
import afield.simulation.physics.*

:::fold the sheet, and the ruler
fun sheet() =
    SimdVerlet(SimdVerlet.State3.empty())
        .addCloth(
            width = 20,
            height = 10,
            spacing = 0.5f,
            stiffness = 60f,
            curvatureStrength = 0f,
            pinned = { col, row -> row == 0 && col % 4 == 0 },
        )

fun apart(a: Cloth, b: Cloth): Double {
    var worst = 0.0
    for (k in 0 until a.count) {
        val i = a.base + k
        val j = b.base + k
        val dx = (a.sim.state.x[i] - b.sim.state.x[j]).toDouble()
        val dy = (a.sim.state.y[i] - b.sim.state.y[j]).toDouble()
        val dz = (a.sim.state.z[i] - b.sim.state.z[j]).toDouble()
        worst = maxOf(worst, sqrt(dx * dx + dy * dy + dz * dz))
    }
    return worst
}

// Frame every panel identically, on a window that just contains all of them — so the panels are
// comparable AND none of them is mostly empty. cellHeight then follows the window's aspect.
fun fit(cloths: List<Cloth>, pad: Double = 0.5): Rect {
    var x0 = Double.MAX_VALUE
    var y0 = Double.MAX_VALUE
    var x1 = -Double.MAX_VALUE
    var y1 = -Double.MAX_VALUE
    for (c in cloths) for (i in c.base until c.end) {
        x0 = minOf(x0, c.sim.state.x[i].toDouble())
        x1 = maxOf(x1, c.sim.state.x[i].toDouble())
        y0 = minOf(y0, c.sim.state.y[i].toDouble())
        y1 = maxOf(y1, c.sim.state.y[i].toDouble())
    }
    return Rect(x0 - pad, y0 - pad, (x1 - x0) + 2 * pad, (y1 - y0) + 2 * pad)
}
:::endfold
val good = sheet()
val bad = sheet()

/*
The bug. Particle (4, 7) keeps four slots, but slot 0 — its downward neighbour — now points at
(16, 2), most of a sheet away. The rest length is measured from the layout, so the constraint starts satisfied
and contributes almost no force: this is the kind of wiring mistake that does not announce itself.
*/
val from = bad[4, 7]
val to = bad[16, 2]
val s = bad.sim.state
val rest =
    kotlin.math
        .sqrt(
            ((s.x[from] - s.x[to]).toDouble()).let { it * it } +
                ((s.y[from] - s.y[to]).toDouble()).let { it * it } +
                ((s.z[from] - s.z[to]).toDouble()).let { it * it },
        )
        .toFloat()
bad.constraints.setSlot(from, 0, to, rest, 60f)

repeat(200) {
    good.step(dt = 1f / 60f, damping = 0.99f, gravity = 2f, iterations = 16)
    bad.step(dt = 1f / 60f, damping = 0.99f, gravity = 2f, iterations = 16)
}

val divergence = apart(good, bad)
:::fold four panels: the wireframe of each, then the solver's own view of each
val window = fit([good, bad])
val pale = vec(0.74, 0.82, 0.94, 0.8)
fun wire(c: Cloth) = c.lines().onEach {
    it.color = pale
    it.thickness = 1.2
}

showPlaneGrid(
    "cloth.lines() — correctly wired\nthe grid, drawn row by row and column by column" to wire(good),
    "cloth.lines() — one slot mis-wired\nfurthest particle from the correct sheet: ${"%.3g".format(divergence)} world units" to
        wire(bad),
    "sim.debugLines() — correctly wired\none segment per live constraint, pins in red" to good.sim.debugLines(),
    "sim.debugLines() — one slot mis-wired\nthe same sheet; the bug is the long diagonal" to bad.sim.debugLines(),
    columns = 2,
    cellWidth = 470,
    cellHeight = (470 * window.h / window.w).toInt(),
    window = window,
)
:::endfold
```

![Four panels. The top two are wireframe drawings of a hanging cloth, one correctly wired and one with a mis-wired constraint slot, and they look the same. The bottom two are the solver's own debug view of the same two sheets; the right-hand one has an extra long diagonal segment running across the sheet that is absent on the left.](assets/physics/debug_view.png)

The top row is the picture you would naturally draw. The caption shows the two sheets more than a
grid spacing apart at their furthest particle, yet the bug is invisible in that drawing, because
`cloth.lines()` walks rows and columns *by index*, so the grid it draws is still the grid you asked
for. The bottom row is the same two sheets with the constraint set drawn instead, and the bug is the
long diagonal running up across the right-hand panel.

The dedup rule keeps that bug visible. A **symmetric** pair (`i → j` *and* `j → i`, as a `Cloth`
grid wires it) is drawn once; a **one-way** constraint is drawn by its owner. Deduplicating on
`j < i` alone would hide the asymmetry the view exists to show.

Two more things about the drawing:

- **It follows the set the simulation actually solves** — `constraints4` if there is one, otherwise
  the 3-slot `constraints`. An unused slot (neighbour `-1`, or zero stiffness) draws nothing, so a
  constraint that was never wired shows up as a *gap*.
- **`thickness` and `pointSize` are in the units the output uses.** Pixels of the mapped frame for
  `showPlane` / `showPlaneGrid`; world units for `Box.lines` and the Field 4 renderers, where
  they want to be very much smaller. The dot radius convention is `pointSize * 3`.

Pass `particles = cloth.base until cloth.end` to draw one cloth out of a busier simulation, and
`velocityScale` to get a whisker per particle of one frame's travel, which is the fastest way to see
that a sheet has begun to vibrate before it becomes visible as motion.

---

## A slinky walking down stairs

Set a slinky going at the top of a flight of stairs and it walks down them on its own, end over
end, on the energy of its fall. The scene below is a [`SlinkyOnStairs`](reference/simulation.md#slinky-kt-slinkyonstairs):
a 40-coil [`Slinky`](reference/simulation.md#slinky-kt-slinky) standing shut on the top step of a
[`StaircaseCollider`](reference/simulation.md#simdverletcolliders-kt-staircasecollider). For its
first 0.6 s a hand lifts the top coil over in an arc and puts it down on the next step, the way
you would start one. Then it lets go, and the slinky is on its own.
[`step`](reference/simulation.md#slinky-kt--slinkyonstairs--step) advances the simulation, and
[`lines`](reference/simulation.md#slinky-kt--slinkyonstairs--lines) draws the current coils and stairs.

Watch the walk at a fifth of its speed, because at full speed a flip takes about a quarter
of a second. It is the same walk whether you play it slowly or quickly: the scene always steps in substeps of 1/600 s,
so a frame of 1/300 s shown sixty times a second is the same walk, slowed by five. The stair and spring controls start the slinky again. The slow-motion slider changes playback
speed without restarting it.

```diffstatic_runner {data-lang=kotlin video="assets/physics/slinky_walk.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="20" fps="24" timeout="300" w="760" h="620" embed=true name="physics-slinky-walk" alt="a rainbow slinky, drawn side-on as forty coloured coil lines on grey stairs, in slow motion: a hand lifts its top coil over in an arc onto the next step down and lets go, and the slinky walks on by itself, its top end falling over the edge and pulling the rest after it while the bottom coils lift, arc over and land past the others, flip after flip, the caption counting flips and steps down"}
:::static
import afield.simulation.physics.*

// Lengths are in coil diameters. The slow-motion factor changes only how fast the picture runs.
var run = 1.5f
var rise = 1.1f
var stiffness = 32000f
var slowMotion = 5

fun start() = SlinkyOnStairs(run = run, rise = rise, stiffness = stiffness)
var scene = start()

controlGroup("slinky") {
    slider("tread depth", min = 1.2, max = 2.6, step = 0.05, initialValue = 1.5) {
        run = it.toFloat()
        scene = start()
    }
    slider("step rise", min = 0.6, max = 3.0, step = 0.05, initialValue = 1.1) {
        rise = it.toFloat()
        scene = start()
    }
    slider("spring constant", min = 8000.0, max = 48000.0, step = 1000.0, initialValue = 32000.0) {
        stiffness = it.toFloat()
        scene = start()
    }
    slider("slow motion", min = 1.0, max = 10.0, step = 1.0, initialValue = 5.0) { slowMotion = it.toInt() }
    button("start again") { down -> if (down) scene = start() }
}

// One frame of the picture every sixtieth of a second, each a slowMotion-th of a sixtieth of the walk.
val clock = AnimationClock.nowSeconds()
var shown = 0.0
loop {
    val now = AnimationClock.nowSeconds() - clock
    var catchUp = 0
    while (shown < now && catchUp++ < 4) {
        scene.step(1f / 60f / slowMotion)
        shown += 1.0 / 60.0
    }
    shown = maxOf(shown, now - 0.1)

    val c = scene.slinky.centroid()
    showPlane(
        scene.lines(),
        window = Rect(c.x - 5.0, c.y - 3.5, 10.0, 7.0),
        width = 720,
        height = 504,
        title = "a slinky walking down stairs · 1/$slowMotion speed",
        caption = "t = ${scene.time.f2} s · ${scene.flips} flips · ${scene.stepsDescended.f1} steps down",
    )
}
```

The hand's arc tips the stack over the edge. From then on each flip is the same three movements:
the coils at the top fall over the nosing and stretch the spring down to the next tread, the
stretched spring pulls the coils left behind up off their step, and they arc over the others and
land beyond them. On these stairs the slinky soon settles into a stride of two or three steps a
flip, and keeps it for as long as there are stairs.

### One flip

Eight moments of one flip, a thirtieth of a second apart, from the same walk once it has settled
into its stride:

```diffstatic_runner {data-lang=kotlin screenshot="assets/physics/slinky_one_flip.png" wait="3.0" capture="box" open-outputs="true" w="1180" h="560" padding="14" name="physics-slinky-one-flip"}
:::static
import afield.simulation.physics.*

// Walk twenty flips into the default scene, then take a picture every two frames.
val scene = SlinkyOnStairs()
while (scene.flips < 20) scene.step()
val moments = (0 until 8).map { k ->
    if (k > 0) repeat(2) { scene.step() }
    "t = ${scene.time.f3} s" to scene.lines(halfWidth = 3.5f)
}

showPlaneGrid(*moments.toTypedArray(), columns = 4, cellWidth = 270, cellHeight = 230)
```

![Eight panels of the rainbow slinky on grey stairs, a thirtieth of a second apart. In the first it lies stretched from one tread down over the nosing; then its violet end lifts off the upper tread and arcs over, the stack folds into a tight curl over the edge, and in the last panel it lies stretched along the lower treads again with the red end now at the back.](assets/physics/slinky_one_flip.png)

The two ends trade places. The violet coils that were at the back lift off and travel over the
whole spring, and the flip ends with the slinky stretched out again, further down the flight,
red end trailing.

### What the model holds

A slinky seen side-on is a stack of short lines, one per coil, and that is how `Slinky` stores it:
two particles per coil, one for each rim, in the same `SimdVerlet` as everything else on this
page.

- **Axial stiffness.** Neighbouring rims are joined by two rail springs in `constraints4`, at
  `stiffness`. Their rest length is shorter than the wire is thick (`preload`), so at rest the
  coils press together and it takes a pull to open them, as with the real toy.
- **Coil–coil contact.** A coil cannot come closer to the next than one wire thickness. The
  contact pushes against the lower coil's face and turns that coil like a lever about the point
  where it is pushed, so a shut stack is stiff in bending (bending it would push one side of a
  coil through its neighbour) while an open stretch bends freely. Touching coils stop dead
  against each other, so every landing loses the energy it should.
- **Shear.** Crossed diagonal springs between neighbouring coils (`shearStiffness`) keep the coils
  stacked across the axis rather than sliding off each other like a deck of cards.
- **Stairs with edges.** The stairs push on each coil along its length, not only at its rims, so
  a step's nosing cannot slip between two particles and hang the slinky on it.

Everything that walks the slinky comes out of the fall. The springs are real springs, and every
projection in the coil pass moves particles along its constraint's whole gradient, so it keeps
momentum and can only take energy out. A slinky stretched open and let go in empty space, with no
drag, snaps shut and rings down to nothing without ever gaining energy
(`SlinkyTest.aSnappedSlinkyOnlyLosesEnergy` checks exactly that), and a shut stack stood on a
floor stays still. The walk is what is left when the
drop of each step pays for the next flip.

### One step at a time, and then it stops

On longer treads the stride changes. The walk below is the same slinky with a softer spring, on
treads 2.1 diameters deep: each flip now lands exactly one step down, the gait a slinky has on a
real staircase. It is also the gait that runs out. One step's drop only just pays for one flip,
and after about twenty of them the slinky lands shut on a tread and stays there. This video
runs at full speed.

```diffstatic_runner {data-lang=kotlin video="assets/physics/slinky_one_step.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="16" fps="24" timeout="300" w="760" h="620" embed=true name="physics-slinky-one-step" alt="the rainbow slinky on stairs with deeper treads, at full speed: each flip lands it exactly one step lower, and after about twenty flips it lands shut on a tread, leaning over, and stays there while the caption stops counting"}
:::static
import afield.simulation.physics.*

val scene = SlinkyOnStairs(run = 2.1f, stiffness = 16000f)

val clock = AnimationClock.nowSeconds()
var shown = 0.0
loop {
    val now = AnimationClock.nowSeconds() - clock
    var catchUp = 0
    while (shown < now && catchUp++ < 4) {
        scene.step()
        shown += 1.0 / 60.0
    }
    shown = maxOf(shown, now - 0.1)

    val c = scene.slinky.centroid()
    showPlane(
        scene.lines(),
        window = Rect(c.x - 5.0, c.y - 3.5, 10.0, 7.0),
        width = 720,
        height = 504,
        title = "one step a flip · tread 2.1, spring 16000",
        caption = "t = ${scene.time.f1} s · ${scene.flips} flips · ${scene.stepsDescended.f1} steps down",
    )
}
```

This slinky comes to rest for the same reason a real one does. Each flip loses a little more
energy at its landing than the step gave it, until it can no longer lift the far end over. Where it comes to rest is less like the toy. The
shut stack ends up leaning over at about 45°, its coils slid sideways over each other, which a
real slinky's wire would not allow: the model's shear springs are softer than a real helix.

### Down an up escalator

Give the staircase a `stepPeriod` and its treads rise, one step every `stepPeriod` seconds, carrying
up whatever stands on them. A slinky can walk down an escalator that is moving up, and stay where
it is. The idea comes from the [slinky escalator benchmark](https://morethanamachine.com/posts/slinky-escalator-benchmark/)
on More Than a Machine.

An escalator moving at a constant speed is no different from still stairs if you ride along with
it: gravity, the spring and the friction against the treads all behave the same way in that
frame; only the still air, a light drag, can tell them apart. So the slinky walks down the moving
treads as it walks down still ones, at its own pace of about ten steps a second, and the
escalator decides only where that walk ends up. Set the
treads rising at the slinky's own pace and it stays put. `SlinkyOnStairs` starts the escalator at
the moment the hand lets go, and gives everything the treads' velocity then, as if the hand had
been riding the escalator all along.

```diffstatic_runner {data-lang=kotlin video="assets/physics/slinky_escalator.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="20" fps="24" timeout="300" w="760" h="620" embed=true name="physics-slinky-escalator" alt="the rainbow slinky in slow motion on grey stairs whose treads rise toward the upper left; it walks end over end down the moving treads, and the caption shows the steps it has walked and the steps the escalator has carried up climbing together"}
:::static
import afield.simulation.physics.*

// 0.09 s per step is about the slinky's own pace on these stairs.
var stepPeriod = 0.09f
val slowMotion = 5

fun start() = SlinkyOnStairs(stepPeriod = stepPeriod)
var scene = start()

controlGroup("escalator") {
    slider("seconds per step", min = 0.06, max = 0.3, step = 0.005, initialValue = 0.09) {
        stepPeriod = it.toFloat()
        scene.stepPeriod = stepPeriod
    }
    button("start again") { down -> if (down) scene = start() }
}

val clock = AnimationClock.nowSeconds()
var shown = 0.0
loop {
    val now = AnimationClock.nowSeconds() - clock
    var catchUp = 0
    while (shown < now && catchUp++ < 4) {
        scene.step(1f / 60f / slowMotion)
        shown += 1.0 / 60.0
    }
    shown = maxOf(shown, now - 0.1)

    // Follow the slinky; the caption says how far the escalator has moved it from its start.
    val c = scene.slinky.centroid()
    val behind = scene.stairsTravelled - scene.stepsDescended
    showPlane(
        scene.lines(),
        window = Rect(c.x - 5.0, c.y - 3.5, 10.0, 7.0),
        width = 720,
        height = 504,
        title = "a slinky on an up escalator · ${scene.stepPeriod.f3} s per step · 1/$slowMotion speed",
        caption = "t = ${scene.time.f2} s · walked ${scene.stepsDescended.f1} steps · " +
            "escalator ${scene.stairsTravelled.f1} · carried up ${behind.f1}",
    )
}
```

The escalator in the video rises at 0.09 s a step, which is about the slinky's own pace on
these stairs. The caption's two counts climb together, and the slinky never gets carried more than
a few steps up from where it was let go.

Thirty seconds on four escalators, plotted as how many steps each slinky has been carried up from
where it was let go (zero is staying put, below zero is outwalking the escalator):

```diffstatic_runner {data-lang=kotlin screenshot="assets/physics/slinky_escalators.png" wait="3.0" capture="box" open-outputs="true" w="1100" h="520" padding="14" name="physics-slinky-escalators"}
:::static
import afield.simulation.physics.*

// Steps carried up from the start, sampled ten times a second, for thirty seconds.
fun carriedUp(scene: SlinkyOnStairs): Pair<List<Double>, List<Double>> {
    val seconds = ArrayList<Double>()
    val steps = ArrayList<Double>()
    var frame = 0
    while (scene.time < 30f) {
        scene.step()
        if (frame++ % 6 == 0) {
            seconds += scene.time.toDouble()
            steps += (scene.stairsTravelled - scene.stepsDescended).toDouble()
        }
    }
    return seconds to steps
}

val (t1, matched) = carriedUp(SlinkyOnStairs(stepPeriod = 0.09f))
val (t2, slower) = carriedUp(SlinkyOnStairs(stepPeriod = 0.12f))
val (t3, slowest) = carriedUp(SlinkyOnStairs(stepPeriod = 0.15f))
val (t4, oneStep) = carriedUp(SlinkyOnStairs(run = 2.1f, stiffness = 16000f, stepPeriod = 0.6f))

showChart(
    Chart(
        title = "steps carried up from the start",
        xLabel = "seconds",
        yLabel = "steps",
    )
        .line("0.09 s per step", t1, matched)
        .line("0.12 s per step", t2, slower)
        .line("0.15 s per step", t3, slowest)
        .line("one step a flip, 0.6 s per step", t4, oneStep)
)
```

![A line chart of steps carried up against seconds, over thirty seconds. The blue line, 0.09 s per step, wanders within about ten steps of zero for the whole run. The orange line, 0.12 s per step, climbs to about 35 steps by eleven seconds, then turns and walks back down past zero. The green line, 0.15 s per step, falls steadily to about minus 105: that escalator is too slow, and the slinky outwalks it. The yellow line, the one-step slinky on a 0.6 s escalator, stays at zero for nine seconds and then rises in a straight line as the stopped slinky rides the escalator up.](assets/physics/slinky_escalators.png)

The slinky walks at its own pace whatever the escalator does. An escalator near that pace holds it
in place (blue); a slower one lets it walk away down the treads (green); and between the two, the
slinky's own small changes of stride carry it up for a while and then back down (orange). The
one-step slinky keeps pace with its slower escalator for nine seconds. Then, as on still stairs,
it runs out, comes to rest on a tread, and rides the escalator up at exactly the treads' speed.

## Implicit cloth: one step as a minimisation

`ImplicitCloth` takes a backward-Euler step, by finding the new positions that minimise the
step’s *incremental potential*.

E(x) = 1/(2h²) · Σ mᵢ ‖xᵢ − x̃ᵢ‖² + Σ ½ k (‖x_a − x_b‖ − L)² + Σ mᵢ g yᵢ

where `x̃ = x + h·v` is where the cloth would go if nothing pulled on it. The first term keeps the
step close to that, the springs pull it back to shape, and gravity pulls it down. Taking a step
means finding the x that makes E smallest, so any optimiser can take it, and how well it did is a
number you can read off: `residual()` is ‖∇E‖, which is zero at the answer.

The sheet is a grid of structural, shear and skip-one bending springs in double precision.
`energy`, `gradient` and `vertexHessian` evaluate E, its gradient and each vertex's 3×3 Hessian
block. Two solvers take the same step:

- `vbdIteration()` is **Vertex Block Descent**: a sweep that moves one vertex at a time by the
  Newton step of its own block, halving the move if it would raise E. A sweep is cheap and local.
- `newtonIteration()` is one **Newton** step for the whole sheet, solved by conjugate gradients on
  spring Hessians clamped to be positive semidefinite, followed by a line search. A step costs
  more, and fixes the whole sheet at once.

```diffstatic {data-lang=kotlin}
val cloth = ImplicitCloth.grid(16, 16, spacing = 0.08)
repeat(60) {
    cloth.beginStep()
    repeat(20) { cloth.vbdIteration() }
    cloth.endStep()
}
```

Both converge to the same step: on a small moving sheet, 4,000 VBD sweeps and 30 Newton steps
agree to within 10⁻⁹ in every coordinate.

Here two copies of a sheet, pinned at two corners, fall under the two solvers at once. The slider
sets how many iterations each gets per time step, and the running simulation picks it up on the
next step. With a few iterations VBD leaves the step unconverged, its residual stays above 1, and
its sheet stretches further than Newton's and wrinkles as it swings.
Newton's residual is around 10⁻⁴ from the first frames:

```diffstatic_runner {data-lang=kotlin capture="box" execution="launch" video="assets/physics/implicit_cloth_drape.mp4" wall-clock="times each solve; the sheets take one step a frame" video-width="1252" video-crf="28" duration="10" fps="10" open-outputs="true" wait-output="true" wait-output-kind="display" wait-output-channel="stats" wait="0.5" timeout="300" w="760" h="560" embed=true name="physics-implicit-cloth-drape" alt="Two wireframe sheets, blue for VBD and orange for Newton-CG, released flat from two pinned corners at four iterations per step. Both fall and swing; the blue sheet stretches further and wrinkles while the orange one stays smooth. A line underneath gives each solver's residual and milliseconds per step."}
import afield.graphics.render.color
import afield.simulation.physics.*

// a sheet lying flat, pinned at its two far corners, so it falls and swings
fun sheet(): ImplicitCloth {
    val cloth = ImplicitCloth.grid(14, 14, spacing = 0.08, stiffness = 800.0)
    for (i in 0 until cloth.n) {
        cloth.x[3 * i + 2] = -cloth.x[3 * i + 1]
        cloth.x[3 * i + 1] = 0.0
    }
    return cloth
}

val names = ["VBD", "Newton-CG"]
val tints = [vec(0.35, 0.75, 1.0, 1.0), vec(1.0, 0.6, 0.25, 1.0)]
var cloths = names.map { sheet() }
var budget = 4
var frame = 0

slider("iterations per step", min = 1.0, max = 30.0, step = 1.0, initialValue = 4.0) { budget = it.toInt() }

loop {
    // start again every 240 steps so the fall is seen again
    if (frame % 240 == 0) cloths = names.map { sheet() }
    frame++
    val picture = ArrayList<FLine>()
    val stats = ArrayList<String>()
    for ((k, cloth) in cloths.withIndex()) {
        val t0 = System.nanoTime()
        cloth.beginStep()
        repeat(budget) { if (k == 0) cloth.vbdIteration() else cloth.newtonIteration() }
        val residual = cloth.residual()
        cloth.endStep()
        val ms = (System.nanoTime() - t0) * 1e-6
        // seen from the front and a little from the side, the sheets side by side
        val f = FLine()
        for (s in 0 until cloth.springs.size / 2) {
            if (cloth.stiffness[s] < 100.0) continue
            val a = cloth.springs[2 * s]
            val b = cloth.springs[2 * s + 1]
            f.moveTo(k * 280 + 120 * (cloth.x[3 * a] + 0.5 * cloth.x[3 * a + 2]), -120 * cloth.x[3 * a + 1])
            f.lineTo(k * 280 + 120 * (cloth.x[3 * b] + 0.5 * cloth.x[3 * b + 2]), -120 * cloth.x[3 * b + 1])
        }
        f.color = tints[k]
        picture += f
        stats += "${names[k]}: |grad E| ${"%.1e".format(residual)}, ${ms.f1} ms"
    }
    lines(picture, channel = "drape", w = 560.0, h = 420.0)
    markdown("stats", "$budget iterations per step · " + stats.joinToString(" · "))
}
```

`ClothSolverRace.race()` solves one step of a moving 16 × 16 sheet both ways from the same state
and records the residual and the energy gap `E − E*` after every iteration. `E*` comes from a
tightly converged Newton solve. Each solver runs three times and the fastest run is kept, and both
axes are logarithmic so the cheap VBD sweeps and the expensive Newton steps fit on one chart:

```diffstatic_runner {data-lang=kotlin screenshot="assets/physics/implicit_cloth_race.png" embed=true wait="10.0" capture="box" open-outputs="true" w="1080" h="900" padding="14" name="physics-implicit-cloth-race" alt="Two log-log charts against wall-clock seconds for one implicit cloth step. VBD's 400 sweeps run from tens of microseconds to 20 milliseconds and bring the residual down by less than one decade; Newton-CG's eight steps start at about a millisecond and reach 1e-9 by 7 milliseconds."}
import afield.simulation.physics.*

// One implicit step of a moving 16 x 16 sheet, solved from the same state both ways.
val curves = ClothSolverRace.race()
var residual = Chart(title = "one step: residual against time", xLabel = "seconds", yLabel = "|grad E|")
var gap = Chart(title = "one step: energy above the minimum against time", xLabel = "seconds", yLabel = "E - E*")
for (chart in [residual, gap]) {
    chart.xKind = ScaleKind.LOG
    chart.yKind = ScaleKind.LOG
}
for (c in curves) {
    // drop the starting point, which sits at zero seconds
    val t = c.seconds.drop(1)
    residual = residual.line(c.name, t, c.residual.drop(1))
    gap = gap.line(c.name, t, c.energyGap.drop(1).map { maxOf(it, 1e-16) })
}
display("residual", residual)
display("gap", gap)
```

On a sheet this size a VBD sweep costs about 50 µs and a Newton step about 1.7 ms, but Newton
reaches 10⁻⁹ in a handful of steps, while VBD's error falls slowly once the fast, local
part of it is gone. Smooth, sheet-wide sag is the slow part for a local method. VBD is the one to
use when you need an approximate step at a fixed, small cost per frame. Use Newton when you need a tightly converged step.

[implicit_cloth_solvers](agent_transcripts.md#implicit_cloth_solvers) has both boxes.

### A `Cloth` stepped by implicit Euler

`cloth.useImplicit(...)` makes an ordinary [`Cloth`](#cloth) take its steps this way. `step` and
`frames` keep their arguments (`iterations` now counts VBD sweeps, or Newton steps with
`newton = true`), and `pin`, `grabNearest`, `moveGrabbed` and `lines()` work as before. Only the
cloth's own particles move; the rest of the `SimdVerlet` stands still while the cloth is stepped
this way. `cloth.implicit = null` goes back to the constraint solve.

The colliders passed to `useImplicit` become terms of E. A vertex that penetrates a collider by
`d` adds `½ κ d²` to E, so the minimisation itself pushes the vertex out. Each contact found at the start of a step also adds Coulomb friction,
with the collider's own `friction`, on how far the vertex slides during the step. Without friction
a draped sheet slides off the ball and keeps going across the floor. `restitution` does nothing
here. A grab is a spring from the node to the hand, another term of E.

```diffstatic {data-lang=kotlin}
val cloth = sim.addCloth(width = 20, height = 20, spacing = 0.1f, pinned = { _, _ -> false })
cloth.useImplicit(SphereCollider(0f, 0.7f, 0f, radius = 0.5f), PlaneCollider(0f, 1f, 0f, offset = 0f))
cloth.step(dt = 1f / 60f, damping = 1f, gravity = -9.8f, iterations = 12)
```

Here a sheet drops onto a ball and a floor and settles. Later in the loop (150 frames in) a
scripted hand lifts one corner and lets go, and the sheet drops again every 420 frames. In Field, drag the drawing to
pick up the nearest node yourself:

```diffstatic_runner {data-lang=kotlin capture="box" execution="launch" video="assets/physics/implicit_cloth_collide.mp4" wall-clock="times each solve; the sheet takes one step a frame" video-width="1252" video-crf="28" duration="9" fps="10" open-outputs="true" wait-output="true" wait-output-kind="display" wait-output-channel="stats" wait="0.2" timeout="300" w="760" h="600" embed=true name="physics-implicit-cloth-collide" alt="A blue wireframe sheet in an oblique view falls onto an orange ball above a grey floor, wraps it, and its skirt settles in folds onto the floor without sliding off. A line underneath gives the solve time per step and the contact energy."}
import afield.simulation.physics.*

// A 20 x 20 sheet held flat above a ball, stepped by implicit Euler. The ball and the floor are
// ordinary SimdVerlet colliders; in the implicit solve they are energy terms the step minimises.
val n = 20
val s = 0.1f
val ball = SphereCollider(0f, 0.7f, 0f, radius = 0.5f).also { it.margin = 0.03f }
val floor = PlaneCollider(0f, 1f, 0f, offset = 0f).also { it.margin = 0.01f }

fun drop(): Cloth {
    val sim = SimdVerlet(SimdVerlet.State3.empty())
    val c = sim.addCloth(
        width = n,
        height = n,
        spacing = s,
        position = { col, row -> vec(col * s - 0.95f, 1.6f, row * s - 0.95f) },
        pinned = { _, _ -> false },
    )
    c.useImplicit(ball, floor)
    return c
}

var cloth = drop()
var sweeps = 12
var frame = 0
// set by a hand's drag; the scripted lift below runs only until somebody drags
var handled = false
var handZ = 0f

slider("VBD sweeps per step", min = 1.0, max = 40.0, step = 1.0, initialValue = 12.0) { sweeps = it.toInt() }

// an oblique view: x to the right, y up, z receding up and to the right
fun sx(x: Double, z: Double) = x + 0.5 * z
fun sy(y: Double, z: Double) = -(y + 0.3 * z)

fun grabAt(px: Double, py: Double) {
    var best = -1 to -1
    var bestD = 0.15
    for (r in 0 until n) for (c in 0 until n) {
        val p = cloth.position(c, r)
        val d = Math.hypot(sx(p.x.toDouble(), p.z.toDouble()) - px, sy(p.y.toDouble(), p.z.toDouble()) - py)
        if (d < bestD) {
            bestD = d
            best = c to r
        }
    }
    if (best.first < 0) return
    val p = cloth.position(best.first, best.second)
    cloth.grabNearest(p.x, p.y, p.z)
    handZ = p.z
}

loop {
    // scripted: lift one corner up and away, let go, drop the sheet again
    if (!handled) {
        val t = frame % 420
        if (t == 0 && frame > 0) cloth = drop()
        if (t == 150) {
            val p = cloth.position(0, 0)
            cloth.grabNearest(p.x, p.y, p.z)
            handZ = p.z
        }
        if (t in 151 until 340) {
            val u = minOf(1.0, (t - 150) / 150.0)
            cloth.moveGrabbed((-0.95 - 0.2 * u).toFloat(), (0.3 + 1.9 * u).toFloat(), handZ)
        }
        if (t == 340) cloth.releaseGrabbed()
    }
    frame++
    val t0 = System.nanoTime()
    cloth.step(dt = 1f / 60f, damping = 1f, gravity = -9.8f, iterations = sweeps)
    val ms = (System.nanoTime() - t0) * 1e-6

    val picture = ArrayList<FLine>()
    val ground = FLine()
    for ((k, xz) in [-1.6 to -1.6, 1.6 to -1.6, 1.6 to 1.6, -1.6 to 1.6, -1.6 to -1.6].withIndex()) {
        if (k == 0) ground.moveTo(sx(xz.first, xz.second), sy(0.0, xz.second))
        else ground.lineTo(sx(xz.first, xz.second), sy(0.0, xz.second))
    }
    ground.color = vec(0.55, 0.55, 0.6, 1.0)
    picture += ground
    val disc = FLine()
    for (k in 0..64) {
        val a = 2 * PI * k / 64
        val x = sx(0.0, 0.0) + 0.5 * cos(a)
        val y = sy(0.7, 0.0) + 0.5 * sin(a)
        if (k == 0) disc.moveTo(x, y) else disc.lineTo(x, y)
    }
    disc.color = vec(1.0, 0.72, 0.28, 1.0)
    disc.thickness = 2.0
    picture += disc
    val sheet = FLine()
    for (r in 0 until n) for (c in 0 until n) {
        val p = cloth.position(c, r)
        val x = sx(p.x.toDouble(), p.z.toDouble())
        val y = sy(p.y.toDouble(), p.z.toDouble())
        if (c + 1 < n) {
            val q = cloth.position(c + 1, r)
            sheet.moveTo(x, y)
            sheet.lineTo(sx(q.x.toDouble(), q.z.toDouble()), sy(q.y.toDouble(), q.z.toDouble()))
        }
        if (r + 1 < n) {
            val q = cloth.position(c, r + 1)
            sheet.moveTo(x, y)
            sheet.lineTo(sx(q.x.toDouble(), q.z.toDouble()), sy(q.y.toDouble(), q.z.toDouble()))
        }
    }
    sheet.color = vec(0.35, 0.75, 1.0, 1.0)
    picture += sheet

    lines(
        picture,
        channel = "drape",
        w = 600.0,
        h = 372.0,
        framing = LinesFraming.Fixed(-2.5, -2.5, 5.0, 3.1),
        onDrag = { e ->
            handled = true
            when (e.phase) {
                LinesDragEvent.Phase.START -> grabAt(e.x, e.y)
                LinesDragEvent.Phase.MOVE ->
                    cloth.moveGrabbed((e.x - 0.5 * handZ).toFloat(), (-e.y - 0.3 * handZ).toFloat(), handZ)
                else -> cloth.releaseGrabbed()
            }
        },
    )
    val held = if (cloth.grabbedIndex >= 0) "holding a node" else "drag the sheet to pick it up"
    markdown(
        "stats",
        "implicit Euler, $sweeps VBD sweeps per step, ${ms.f1} ms · " +
            "contact energy ${cloth.implicit!!.contactEnergy.f2} · $held",
    )
}
```

The penalty lets a vertex sink about `m g / κ` into a surface before it holds. Raise
`contactStiffness` for less, at the cost of more iterations. `ColliderPenalty` is the term itself,
and goes into a bare `ImplicitCloth` through `cloth.potentials`.
[implicit_cloth_drape](agent_transcripts.md#implicit_cloth_drape) is this box.

## Rigid bodies in the plane

Draw some shapes, give them weight and let them fall. A
[`Dyn4jScene`](reference/simulation.md#dyn4jscene-kt-dyn4jscene) turns drawn `FLine`s into solid bodies
that tumble, stack and knock each other over, using the [dyn4j](https://dyn4j.org) engine.
[`addLine`](reference/simulation.md#dyn4jscene-kt--dyn4jscene--addline) makes a body where the line is
drawn, `step` moves the world on, and [`lines`](reference/simulation.md#dyn4jscene-kt--dyn4jscene--lines)
gives you every line back where its body has got to, with its colour and fill, ready for `showPlane`.

This box drops stars, hooks, planks and balls into a tray. The tray is `STATIC`, so it stays where it is:

```diffstatic_runner {data-lang=kotlin video="assets/physics/rigid_pile.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="9" fps="24" timeout="300" w="760" h="520" embed=true name="physics-rigid-pile" alt="twenty-eight brightly coloured stars, C-shaped hooks, planks and balls rain into a grey tray with leaning walls, bounce off each other, tumble and roll, and settle into a heap with hooks hanging over their neighbours"}
:::static
import afield.simulation.physics.*

val scene = Dyn4jScene(gravityY = 9.8)

// The tray: a floor and two leaning walls, in one line.
val ground = FLine().moveTo(-7, -1).lineTo(-6, 5).lineTo(6, 5).lineTo(7, -1).lineTo(8, -1).lineTo(8, 6).lineTo(-8, 6).lineTo(-8, -1).close()
ground.color = vec(0.35, 0.37, 0.42, 1.0)
ground.filled = true
scene.addLine(ground, DynBodyKind.STATIC)

// Three of the four shapes, drawn about the origin. The fourth is a circle.
val star = FLine().also { f ->
    for (k in 0 until 10) {
        val r = if (k % 2 == 0) 0.9 else 0.4
        f += vec(r * sin(k * PI / 5), -r * cos(k * PI / 5))
    }
}.close()
val hook = FLine().moveTo(-0.8, -0.8).lineTo(0.8, -0.8).lineTo(0.8, -0.4).lineTo(-0.4, -0.4).lineTo(-0.4, 0.4).lineTo(0.8, 0.4).lineTo(0.8, 0.8).lineTo(-0.8, 0.8).close()
val plank = FLine().rect(-1.2, -0.2, 2.4, 0.4)

for (k in 0 until 28) {
    val line = [star, hook, plank, FLine().circle(0, 0, 0.55)][k % 4] + vec(-4.5 + (k * 2.9) % 9, -2.0 - k * 1.1)
    line.color = okhsl(k * 47.0, 0.8, 0.65, 1.0)
    line.filled = true
    scene.addLine(line)
}

loop {
    repeat(4) { scene.step(1.0 / 240) }
    showPlane(scene.lines(), window = Rect(-8.0, -4.0, 16.0, 10.0), width = 720, height = 450)
}
```

Lengths are in metres and `y` grows downwards, as it does on the canvas, so gravity is `+9.8`. Try
changing the shapes: any closed line works, dents and all, and the hooks here really do catch on one
another. A line of several closed pieces is one body, and a hole is filled in. An open line, such as a ramp or a
hill, can be a `STATIC` body for things to land on. Give an open line a `thickness` and it can move as well, as a
chain of bars that wide.

A line's `density`, `friction` and `restitution` (its bounce, from 0 to 1) are arguments to `addLine`. Four
short steps a frame rather than one long one stop fast, small things from passing through thin ones.

### Alphabet soup

Letters are lines too: `layoutText` gives [one `FLine` per letter](typography_examples.md). Here a
word goes into a bowl three times, and a paddle stirs it. Change `word` to anything you like, and turn the
paddle and gravity up and down while it runs.

```diffstatic_runner {data-lang=kotlin video="assets/physics/rigid_soup.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="14" fps="24" timeout="300" w="760" h="720" embed=true name="physics-rigid-soup" alt="the letters of 'alphabet soup', three times over and each its own colour, fall into a grey bowl, where a white cross-shaped paddle turning steadily pushes them up one side until they slide and tumble back down over each other; above it are two sliders, stirring and gravity"}
:::static
import afield.simulation.physics.*

val word = "alphabet soup"
var turning = 2.0

val scene = Dyn4jScene(gravityY = 9.8)

// The bowl: down the inside, up the outside.
val bowl =
    FLine().moveTo(-6, -4.5).cubicTo(-6, 7, 6, 7, 6, -4.5).lineTo(6.5, -4.5).cubicTo(6.5, 7.7, -6.5, 7.7, -6.5, -4.5).close()
bowl.color = vec(0.35, 0.37, 0.42, 1.0)
bowl.filled = true
scene.addLine(bowl, DynBodyKind.STATIC)

// The paddle is a cross, standing in the bottom of the bowl.
val paddle = FLine().rect(-1.9, 1.25, 3.8, 0.3).rect(-0.15, -0.5, 0.3, 3.8)
paddle.color = vec(0.95, 0.95, 0.95, 1.0)
paddle.filled = true
val stirrer = scene.addLine(paddle, DynBodyKind.STATIC)

// Three helpings of the word, one line per letter.
val letters = (0 until 3).flatMap { layoutText(word, typeface("SansSerif", 170.0)).toFLines() }
letters.forEachIndexed { i, letter ->
    val line = letter * 0.01
    val c = line.center()
    line.color = okhsl(i * 31.0, 0.8, 0.7, 1.0)
    line.filled = true
    scene.addLine(line - c + vec(-3.0 + (i * 2.3) % 6, -4.0 - i * 0.7, 0), friction = 0.3, restitution = 0.2)
}

controlGroup("soup") {
    slider("stirring", min = -5.0, max = 5.0, step = 0.1, initialValue = turning) { turning = it }
    slider("gravity", min = 0.0, max = 20.0, step = 0.1, initialValue = 9.8) { scene.world.setGravity(0.0, it) }
}

loop {
    scene.setBodyVelocity(stirrer, 0.0, 0.0, turning)
    repeat(4) { scene.step(1.0 / 240) }

    // Whatever is flung out of the bowl goes back to where it was drawn.
    for (letter in scene.allBodyStates()) if (letter.position.y > 7) {
        scene.setBodyTransform(letter.handle, 0.0, 0.0, 0.0)
        scene.setBodyVelocity(letter.handle, 0.0, 0.0, 0.0)
    }
    showPlane(scene.lines(), window = Rect(-7.0, -5.0, 14.0, 10.0), width = 720, height = 514)
}
```

A `STATIC` body ignores gravity and collisions, but it moves if you give it a velocity, so
[`setBodyVelocity`](reference/simulation.md#dyn4jscene-kt--dyn4jscene--setbodyvelocity) on the paddle's
handle makes it a motor. [`setBodyTransform`](reference/simulation.md#dyn4jscene-kt--dyn4jscene--setbodytransform)
is measured from where the line was drawn, which is why zeros put an escaped letter back.
`applyImpulse` kicks a body, `removeBody` takes one out, and `scene.world` is the dyn4j world itself,
for hinges, ropes and springs.

[rigid_bodies_2d](agent_transcripts.md#rigid_bodies_2d) has both boxes, ready to open. To drop something you
drew by hand, such as a flowchart or a doodle in the drawing layer, you need no scene:
[`notation.gravity()`](drawing_and_notation.md#letting-the-drawing-fall) makes the drawing itself fall.

## Also in the box

`afield.simulation.physics` holds more than the particle solver, and the rest is not covered here:

- **The world layer** — `Collider`/`ColliderSet` (sphere, plane, box, capsule and a general signed
  distance function), `Tearing` and `Wind`, which let a sheet drape, come apart and fly, and which
  act on a [`Strand`](#strand) just as they do on a cloth. A collider is a **post-solve position projection**
  rather than a force, and that choice falls straight out of the equivalence above: a penalty force
  runs once against springs that are acting at `stiffness × iterations`, so it either fails to hold
  or explodes.
- **`OctreeBarnesHut`** — an octree with Barnes–Hut summarisation, for the *n*-body case where every
  particle pulls on every other one.
- **`PointDriver`**, in `PointController.kt` — a standalone position controller, position in and
  force out, which identifies the host integrator as it runs. It is not what `grabNearest` uses;
  that is the much plainer PID in `SimdVerlet.addPidPositionController`.
- **[`JoltPhysicsWorld`](reference/simulation.md#joltphysicsworld-kt-joltphysicsworld)** — rigid bodies
  in 3D, by way of the Jolt engine: the counterpart of
  [`Dyn4jScene`](#rigid-bodies-in-the-plane). `SimdVerlet` has no notion of a rigid body. Its
  colliders project particles out of shapes rather than resolving two-body contacts. A collider
  with a velocity carries what it touches, but nothing it touches pushes back on it. In the plane,
  `SimdVerletDyn4jBridge` does let particles push on bodies: see
  [Ropes and cloth that push back](#ropes-and-cloth-that-push-back).
- **`afield.simulation.physics.pressure`** — a closed triangle mesh relaxed as a pressurized
  membrane, with tethers and supports. [Pressure membranes](pressure_membranes.md) covers it.

## Solve a material or flow field

Use the optional Kratos worker when you want a field such as stress, temperature or velocity
inside or around a shape.

- [Structural playground](agent_transcripts.md#kratos_structural_playground) compares two element
  orders under the same load on an L-bracket. [Into Kratos](tetgen.md#into-kratos) shows how to
  prepare the volume mesh.
- [Thermal playground](agent_transcripts.md#kratos_thermal_playground) lets you vary the shape and
  conductivity and look at the resulting temperature field.
- [Flow playground](agent_transcripts.md#kratos_flow_playground) integrates streamlines through
  the solved flow around an obstacle and colours them by speed.
- [Parameter study](agent_transcripts.md#kratos_parameter_study) runs repeated thermal solves and
  compares the results on a heat map, with the chosen shape beside it.

## Where to look next

- [Simulation reference](reference/simulation.md) lists the available solvers and their inputs.
- [Frames and the Animation Loop](animation_time_model.md#a-physics-system-in-the-loop) — the same
  cloth as a moving picture, and the argument for a fixed `dt`. It also has the generator layer that
  `addPidPositionController` is written in.
- [Agent Transcript Gallery](agent_transcripts.md#cloth_simdverlet_start) — `cloth_simdverlet_start`, the openable
  starting point.
- [FLine Examples](fline_examples.md) — `debugLines()` and `cloth.lines()` both return `FLine`s,
  so everything you can do to a line applies to them.
- [Agent Transcript Gallery](agent_transcripts.md#slinky_escalator) — `slinky_escalator`, the
  walking slinky with its sliders, as an openable document.
- The slinky is open for more. Stiffer shear, so that a stopped slinky rests square instead of
  leaning; a one-step gait that keeps going rather than running out (heavier
  coils, a stiffer shut stack, or stairs whose drop pays for exactly one flip); the slinky in
  3D, with coils as rings, which needs a shear model that stands without pumping energy; and the
  same walk in real units against a filmed toy. The sweeps so far are in
  [`SLINKY_ESCALATOR.md`](https://github.com/OpenEndedGroup/Field4/blob/main/dev_docs/physics/SLINKY_ESCALATOR.md).
- [Driving a car: engine, gearbox and tyre forces](vehicle_dynamics.md) — a rigid car on Pacejka
  tyres, with load transfer, a drivetrain and a drift you can watch the tyres make.
- [Evolving Creatures](evolving_creatures.md) — bodies of points and springs simulated with
  `SimdVerlet`, which a genetic algorithm breeds to swim on water or crawl along a floor.
- [Letting the drawing fall](drawing_and_notation.md#letting-the-drawing-fall) — the same rigid bodies
  under the drawing layer, with arrows for ropes.
- [Visualizers & Controls](visualizers.md) and [Field's 3D Output](three_output.md) — where
  to send those lines other than `showPlane`.

??? aside "Design notes"
    [`SIMDVERLET_4_CONSTRAINTS.md`](https://github.com/OpenEndedGroup/Field4/blob/main/dev_docs/physics/SIMDVERLET_4_CONSTRAINTS.md) has the four-slot design
    rationale and the list of runnable entry points;
    [`SIMDVERLET_5_WORLD.md`](https://github.com/OpenEndedGroup/Field4/blob/main/dev_docs/physics/SIMDVERLET_5_WORLD.md) has the argument and measurements behind
    colliders as projections.

## API reference

- Constructing cloth, strands and collision constraints:
  [`SimdVerlet`](reference/simulation.md#simdverlet-kt-simdverlet) —
  [`addCloth`](reference/simulation.md#cloth-kt--addcloth) —
  [`addStrand`](reference/simulation.md#strand-kt--addstrand) and
  [`Strand`](reference/simulation.md#strand-kt-strand).
