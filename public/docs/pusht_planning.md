# Push-T: Planning with a Learned World Model

A round pusher has to shove a T-shaped block across a table until it sits on a goal pose. It can
only push, never pull, and the T has to be turned as well as moved, so getting it there takes a
plan: go round to the far side, push off-centre to turn it, come back and push it straight.

This page plans that by sampling. A planner tries a few hundred short sequences of pusher moves in
its imagination, keeps the best handful, tries again near them, and executes the first move of the
winner. Then it looks at where the T actually went and does it all again. What the planner imagines
with is a toggle: the exact simulation, or a world model learned from watching the T being pushed.

```diffstatic_runner {data-lang=kotlin video="assets/pusht_planning/hero.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="20" fps="10" timeout="900" w="600" embed=true name="pusht-hero-video" alt="The learned ensemble planner on a mid-distance task: a blue pusher disc and a filled orange T on a dark table with a green goal outline. In the planning frames a spray of blue sampled pusher paths around the disc narrows over five rounds; between them the pusher drives into the T's bar and turns it towards the goal, trailing a thin gold path"}
import afield.ai.planning.*

watchdog = 900
// Plan three episodes with the learned ensemble first, then play them back.
val model = PlanningModel.Ensemble(EnsembleDynamics.bundled())
val random = kotlin.random.Random(4)
val tiers = [defaultTiers[1], defaultTiers[2], defaultTiers[2]]
val films = tiers.map { tier ->
    val task = randomTask(random, tier.distance, tier.turn).let { PushTTask(it.first, it.second) }
    task to pushTFilm(task, model, fanCount = 24, label = tier.name + " task")
}

/*
One frame per decision, at the simulation's own 0.1 s per decision. Every fifteenth decision the
planner's five cross-entropy rounds are each held for 0.6 s, so the fan can be seen narrowing.
*/
// The film's clock is the wall clock, so it plays at real speed however fast the panel redraws.
val starts = films.runningFold(0) { at, (_, film) -> at + film.size }
val total = starts.last()
val t0 = System.nanoTime()
loop {
    val frame = ((System.nanoTime() - t0) / 100_000_000L % total).toInt()
    val f = starts.indexOfLast { it <= frame }.coerceAtMost(films.size - 1)
    val (task, film) = films[f]
    val shot = film[frame - starts[f]]
    showPlane(
        pushTScene(shot, task.goal),
        title = shot.caption,
        width = 560,
        height = 560,
        window = Rect(0.0, 0.0, 1.0, 1.0),
        interactive = false,
        yUp = true,
    )
    delay(20)
}
```

The film above is the learned planner at work on three tasks. Each decision is shown for the 0.1 s
it takes in the simulation, so the pushing plays at real speed; every fifteenth decision is slowed
down to show the planner's five rounds of sampling, 0.6 s each, the faint discarded samples fading
as the fan narrows onto the bright elite plans.

The whole story has two halves. A first learned model, trained in Field on tens of thousands of
transitions, solved 11 of 60 test tasks. A second, trained on 771,127 transitions of contact-rich
pushing with a model built for contact, solves 54 of 60, against 50 for the same planner with the
exact simulation. What separates them is one measurement: how far the imagined T drifts from the
real one.

The method follows LeWorldModel (Maes, Le Lidec, Scieur, LeCun and Balestriero,
[arXiv 2603.19312](https://arxiv.org/abs/2603.19312)), and in particular Haddy Alchaer's
explainer of it, [*JEPA world models*](https://haddyalchaer.com/jepa), whose two toggles —
learned against exact physics, and subgoals for long horizons — are the measurements below.
Everything here is built from the method; the code and numbers are Field's own.

## The task

`PushT` is a small exact rigid simulation: the table is the unit square, the T's bar is 0.2 wide,
the pusher is a disc of radius 0.025 that goes exactly where it is told (as a robot fingertip under
position control does) at up to half a table per second. The T has ground friction that takes most
of its speed away within a tenth of a second, and Coulomb friction where the pusher touches it.

A whole world is eight numbers, `[x, y, θ, vx, vy, ω, px, py]`, and `copy()` is an array copy. That
is why this is not a [`Dyn4jScene`](physics.md): a planner copies the world tens of thousands of
times per decision.

```diffstatic {data-lang=kotlin}
val world = PushT.at(x = 0.4, y = 0.4, angle = 0.0, px = 0.4, py = 0.22)
world.step(0.0, 0.03) // move the pusher 0.03 up over 0.1 s
PushTTolerance().reached(world, goal) // within 0.03 and 15 degrees of goal = [x, y, θ]
```

## The planner

`CemPlanner` is the cross-entropy method run as model-predictive control. Each decision samples
160 sequences of 20 moves (two seconds) from a Gaussian, scores each with a `PlanningModel`,
refits the Gaussian to the best 12, and repeats five times. It executes the first move of the
mean, shifts the rest of the plan forward one step to start the next decision from, and plans
again from wherever the world went.

The score is how far the imagined T ends from the goal pose (translation plus 0.1 × the turn in
radians), plus a little for being far on the way, plus a reach term that pulls the pusher towards
where the T is *now* when it is more than 0.14 away — without it, a pusher that starts out of
contact sees every plan score the same.


```diffstatic_runner {data-lang=kotlin screenshot="assets/pusht_planning/exact_fan.png" wait="3.0" capture="box" open-outputs="true" padding="12" timeout="300" name="pusht-exact-fan" alt="A square table seen from above. A filled orange T sits left of centre, a blue disc touching its bar; a green T outline marks the goal up and to the right. From the disc fans out a spray of faint grey-blue paths, a few bright blue ones among them, and from the T's centre a matching fan of faint orange paths: every sequence of moves the planner tried at this decision and where it imagined the T would go."}
import afield.ai.planning.*

// A T at rest, the pusher below it, and a goal up and to the right, turned 70 degrees.
val world = PushT.at(0.38, 0.4, 0.0, 0.38, 0.22)
val goal = doubleArrayOf(0.62, 0.62, 1.2)
val planner = CemPlanner(PlanningModel.Exact)

// Twelve decisions, each executed in the simulation; the last one keeps its rollouts for drawing.
val trail = arrayListOf(world.state.copyOf())
repeat(12) { i ->
    val a = planner.act(world, goal, keepFan = i == 11)
    world.step(a[0], a[1])
    trail += world.state.copyOf()
}

showPlane(
    pushTScene(world, goal, planner, trail),
    title = "one decision of the exact-physics planner",
    caption = "faint: sampled plans; bright: the elites the next round is fitted to",
    width = 560,
    height = 560,
    window = Rect(0.0, 0.0, 1.0, 1.0),
    interactive = false,
    yUp = true,
)
```

![A square table seen from above. A filled orange T sits left of centre, a blue disc touching its bar; a green T outline marks the goal up and to the right. From the disc fans out a spray of faint grey-blue paths, a few bright blue ones among them, and from the T's centre a matching fan of faint orange paths: every sequence of moves the planner tried at this decision and where it imagined the T would go.](assets/pusht_planning/exact_fan.png)

## A first learned model, and how it failed

`trainLatentWorldModel` learns two networks from 600 episodes of random play (a pusher that keeps
lunging at the T from wherever it is) and 80 episodes of the exact planner pushing with noise on
every move, which is where most of the contact is:

- an **encoder** from the T's pose to an 8-number latent, and
- a **predictor** from (latent, pusher, move) to the next latent.

It is never asked to reconstruct the T, only to predict its own encoding of the next step. Asked
only that, an encoder could map every pose to one point and predict perfectly; a regulariser that
pulls each batch of latents towards zero mean and identity covariance stops it. (The paper's
regulariser tests the whole distribution against an isotropic Gaussian; this is its first two
moments.) Each training sample unrolls the predictor eight steps on recorded moves, so it is trained
against its own compounding error.

After training, a small **probe** is fitted on the frozen encoder to read the T's pose back off a
latent. It never shapes the latent; it lets the planner score an imagined latent by the pose it
stands for (`PlanningModel.Learned(model)`), and lets the figure draw where the model thinks the T
goes. `PlanningModel.Learned(model, useProbe = false)` scores raw latent distance to the encoded
goal instead, as the paper does.

The second chart below is the number that decides everything else: how far the imagined T drifts
from the real one, step by step, when the predictor runs open loop on recorded exact-planner
pushes.

```diffstatic_runner {data-lang=kotlin screenshot="assets/pusht_planning/learned_fan.png" wait="3.0" capture="box" open-outputs="true" padding="12" timeout="600" name="pusht-learned-fan" alt="Two panels. The open-loop drift of the imagined T grows from 0.017 at step 0 to 0.22 at step 20, crossing the 0.03 success tolerance after one step. On the table, after twelve decisions of the learned planner, the T has not moved and the pusher is far to its right, its fan of sampled paths staying clear of the T, while the orange imagined-T paths all run from the T up onto the green goal outline."}
import afield.ai.planning.*

watchdog = 600 // training holds the box for a minute or two
// Random play, then encoder and predictor trained together.
val model = trainLatentWorldModel()
val drift = rolloutPoseError(model)

showChart(
    Chart(title = "imagined vs real T, open loop", xLabel = "steps of 0.1 s", yLabel = "pose error")
        .line("probe reading of the imagined latent", drift.indices.toList(), drift.toList())
        .rule(0.03, "success tolerance"),
    channel = "drift",
)

val world = PushT.at(0.38, 0.4, 0.0, 0.38, 0.22)
val goal = doubleArrayOf(0.62, 0.62, 1.2)
val planner = CemPlanner(PlanningModel.Learned(model))
val trail = arrayListOf(world.state.copyOf())
repeat(12) { i ->
    val a = planner.act(world, goal, keepFan = i == 11)
    world.step(a[0], a[1])
    trail += world.state.copyOf()
}
showPlane(
    pushTScene(world, goal, planner, trail),
    channel = "plan",
    title = "the learned-model planner, same task",
    caption = "orange: where the probe reads the imagined T going, per sampled plan",
    width = 560,
    height = 560,
    window = Rect(0.0, 0.0, 1.0, 1.0),
    interactive = false,
    yUp = true,
)
```

![Two panels. The open-loop drift of the imagined T grows from 0.017 at step 0 to 0.22 at step 20, crossing the 0.03 success tolerance after one step. On the table, after twelve decisions of the learned planner, the T has not moved and the pusher is far to its right, its fan of sampled paths staying clear of the T, while the orange imagined-T paths all run from the T up onto the green goal outline.](assets/pusht_planning/learned_fan.png)

One step out, the imagined T is already 0.03 from the real one, the whole success tolerance; by
five steps it is 0.11 and by twenty 0.22, barely better than assuming the T never moves at all
(the chart further down puts the two side by side). The planner figure shows what that does. Every
sampled plan keeps the pusher well clear of the T, and the probe reads every imagined T sliding up
onto the goal regardless: the model predicts motion without contact, and the planner, which picks
whatever the model scores best, picks plans that exploit exactly that error. With the exact
simulation in its place the same planner solves the same task.

Trained on random play alone (24,000 transitions), this model solved 11 of 60 tasks at twenty per
tier; adding 80 episodes of noisy exact-planner pushing and scoring by the probe's pose, 3 of 18 at
six per tier. Re-anchoring the pusher's frame on the probe every step made it worse.

## What changed

The drift says the model has to get contact right, and contact looks the same from the T's point
of view wherever the T is on the table. Five things changed at once:

- **Data.** `PushTDatasetExport` writes 771,127 transitions from 36,200 episodes of the same
  simulation: 30,000 of a pusher that picks a point on the T's outline and pushes through it, 5,000
  of random play, 1,200 of the exact planner pushing with noise.
- **The T's frame.** `EnsembleDynamics` rotates the pusher's position, the move and the T's velocity
  into the frame of the T *as imagined at that step*, and predicts the pose change and the next
  velocity in that frame. The pose change is multiplied by a learned "does the T move" output
  between 0 and 1, so a pusher that is nowhere near the T cannot move it.
- **Multi-step loss.** It is trained open loop over 20 steps, the planner's horizon, so compounding
  error is what the loss measures.
- **An ensemble.** Five members are trained on different batches.
- **A disagreement penalty.** `PlanningModel.Ensemble` scores a plan by the members' mean pose cost
  plus their spread at the end, so a plan only one member believes in is not chosen.

There is no encoder: the state the model carries is the T's pose and velocity, which is all a
plan's cost needs. [`python/pusht_train/train.py`](https://github.com/OpenEndedGroup/Field4/blob/main/python/pusht_train/train.py)
trains the five members together, about 400 s on one RTX 4090, and writes the 100 kB
`pusht_ensemble.bin` that `EnsembleDynamics.bundled()` loads into Field; its docstring has the
steps to reproduce it.

```diffstatic_runner {data-lang=kotlin screenshot="assets/pusht_planning/drift.png" wait="3.0" capture="box" open-outputs="true" padding="12" timeout="900" name="pusht-drift" alt="Open-loop pose error of the imagined T against steps of 0.1 s for three predictors on the same windows: the first, latent model, the baseline that assumes the T never moves, and the ensemble in the T's frame, with the 0.03 success tolerance drawn as a rule"}
import afield.ai.planning.*

watchdog = 900
// Both models, the same 200 windows of exact-planner pushing the models never saw.
val latent = rolloutPoseError(trainLatentWorldModel()).drop(1) // entry 0 is the probe on the start
val ensemble = ensembleDrift(EnsembleDynamics.bundled())
val still = staticDrift()
val steps = (1..20).toList()

showChart(
    Chart(title = "imagined vs real T, open loop", xLabel = "steps of 0.1 s", yLabel = "pose error")
        .line("first model (latent)", steps, latent)
        .line("T never moves", steps, still.toList())
        .line("ensemble in the T's frame", steps, ensemble.toList())
        .rule(0.03, "success tolerance"),
)
```

![Open-loop pose error of the imagined T against steps of 0.1 s for three predictors on the same windows: the first, latent model, the baseline that assumes the T never moves, and the ensemble in the T's frame, with the 0.03 success tolerance drawn as a rule](assets/pusht_planning/drift.png)

On the same 200 windows the first model is 0.030 from the real T after one step, 0.108 after five
and 0.222 after twenty; predicting that the T never moves is 0.018, 0.079 and 0.173 (measured by
`train.py` on its held-out windows; `staticDrift()` draws it here). The ensemble is 0.0056, 0.019
and 0.068: inside the success tolerance for the first eight steps, and the planner, which replans
every step, only ever acts on the first.

```diffstatic_runner {data-lang=kotlin video="assets/pusht_planning/side_by_side.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="10" fps="10" timeout="900" w="900" embed=true name="pusht-side-by-side-video" alt="The same far task planned twice, side by side: on the left with the first, latent model, on the right with the ensemble, each panel showing the pusher, the T, the goal outline and the planner's fan"}
import afield.ai.planning.*

watchdog = 900
// One far task, planned with the first model (left) and the ensemble (right).
val random = kotlin.random.Random(4)
randomTask(random, defaultTiers[1].distance, defaultTiers[1].turn) // the hero film's first task
val task = randomTask(random, defaultTiers[2].distance, defaultTiers[2].turn).let { PushTTask(it.first, it.second) }
val first = pushTFilm(
    task,
    PlanningModel.Learned(trainLatentWorldModel()),
    maxSteps = 60,
    collapseEvery = 1000,
    fanCount = 16,
    label = "first model",
)
val second = pushTFilm(
    task,
    PlanningModel.Ensemble(EnsembleDynamics.bundled()),
    maxSteps = 60,
    collapseEvery = 1000,
    fanCount = 16,
    label = "ensemble",
)
val length = maxOf(first.size, second.size)

val t0 = System.nanoTime()
loop {
    val i = ((System.nanoTime() - t0) / 100_000_000L % (length + 10)).toInt()
    val a = first[minOf(i, first.size - 1)]
    val b = second[minOf(i, second.size - 1)]
    showPlaneGrid(
        a.caption to pushTScene(a, task.goal),
        b.caption to pushTScene(b, task.goal),
        columns = 2,
        cellWidth = 420,
        cellHeight = 420,
        window = Rect(0.0, 0.0, 1.0, 1.0),
        yUp = true,
    )
    delay(20)
}
```


## Learned against exact, with and without subgoals

`MemoryGraph` finds subgoals in remembered experience, as the essay does: every recorded
exact-planner push is a chain of poses joined by edges of cost 1, any two poses closer than 0.05 are
joined by a jump of cost 3, and the cheapest path from start to goal gives a waypoint every fourth
node. (`subgoals(start, goal)`, a straight line in pose, is the fallback.) `runEpisode` aims the
planner at each waypoint in turn, moving on when it is within three times the tolerance.
`pushTBenchmark` runs the planners on the same random tasks at three distances: near (0.08 and
22°), mid (0.2 and 60°) and far (0.35 and 120°), 200 decisions (20 s) each.

```diffstatic_runner {data-lang=kotlin screenshot="assets/pusht_planning/success.png" wait="3.0" capture="box" open-outputs="true" padding="12" timeout="2700" name="pusht-success" alt="A bar chart of success rate over twelve configurations at three tasks a bar. Exact planner without and with subgoals: near 0.67 and 0.67, mid 0.67 and 0, far 1 and 1. Ensemble without and with subgoals: near 0.67 and 0.67, mid 0.67 and 0.67, far 1 and 0.67."}
import afield.ai.planning.*

watchdog = 2700 // the ensemble planner's episodes take a while inside Field
val results = pushTBenchmark(
    mapOf("exact" to PlanningModel.Exact, "ensemble" to PlanningModel.Ensemble(EnsembleDynamics.bundled())),
    tasksPerTier = 3,
    graph = MemoryGraph.fromPlannerPlay(),
)
showChart(
    Chart(title = "solved within 20 s, 3 tasks per bar", yLabel = "success rate")
        .bars(
            "solved",
            results.map { "${it.tier} ${if (it.model == "exact") "E" else "L"}${if (it.subgoals) "+s" else ""}" },
            results.map { it.rate },
        ),
)
```

![A bar chart of success rate over twelve configurations at three tasks a bar. Exact planner without and with subgoals: near 0.67 and 0.67, mid 0.67 and 0, far 1 and 1. Ensemble without and with subgoals: near 0.67 and 0.67, mid 0.67 and 0.67, far 1 and 0.67.](assets/pusht_planning/success.png)

`E` is the exact planner, `L` the learned ensemble, `+s` with memory-graph subgoals. Three tasks a
bar keeps the figure to a quarter of an hour; it is a picture of the comparison, not the
measurement. At twenty tasks per tier (seed 11), the full measurement:

| tasks (20 each) | exact | exact + subgoals | ensemble | ensemble + subgoals | first model |
| --- | --- | --- | --- | --- | --- |
| near: 0.08, 22° | 12 | 12 | 16 | 14 | 6 |
| mid: 0.2, 60° | 18 | 13 | 18 | 14 | 3 |
| far: 0.35, 120° | 20 | 17 | 20 | 16 | 2 |
| total | 50 | 42 | 54 | 44 | 11 |

The ensemble planner solves 54 of 60, the exact planner 50. The difference is all in the near
tasks (16 against 12), where the T is already almost in place and correcting a few centimetres
means going round to the other side of it. This page has not isolated why the ensemble does better
there.

## Subgoals: the open question

Subgoals hurt both planners: 42 against 50 for the exact planner, 44 against 54 for the ensemble. A
two-second plan already sees far enough to solve the far tasks outright, and every waypoint costs
the time it takes to settle the T within three times the tolerance on the way. Subgoals are a fix
for a planner that cannot see far enough, so the last measurement shortens the exact planner's
horizon on the far tasks, with straight-line subgoals:

```diffstatic_runner {data-lang=kotlin screenshot="assets/pusht_planning/horizon.png" wait="3.0" capture="box" open-outputs="true" padding="12" timeout="900" name="pusht-horizon" alt="Success rate of the exact planner on far tasks against planning horizon of 5, 10 and 20 steps, one line without subgoals (0.6, 0.9, 0.9) and one with (0.7, 0.7, 0.8)."}
import afield.ai.planning.*

watchdog = 900
val horizons = [5, 10, 20]
val runs = horizons.map { h ->
    pushTBenchmark(
        mapOf("exact" to PlanningModel.Exact),
        tiers = [defaultTiers.last()],
        tasksPerTier = 10,
        options = CemOptions(horizon = h),
    )
}
showChart(
    Chart(
        title = "exact planner on far tasks, 10 per point",
        xLabel = "horizon (steps of 0.1 s)",
        yLabel = "success rate",
    ).line("no subgoals", horizons, runs.map { r -> r.first { !it.subgoals }.rate })
        .line("subgoals", horizons, runs.map { r -> r.first { it.subgoals }.rate })
        .points("no subgoals", horizons, runs.map { r -> r.first { !it.subgoals }.rate })
        .points("subgoals", horizons, runs.map { r -> r.first { it.subgoals }.rate }),
)
```

![Success rate of the exact planner on far tasks against planning horizon of 5, 10 and 20 steps, one line without subgoals (0.6, 0.9, 0.9) and one with (0.7, 0.7, 0.8).](assets/pusht_planning/horizon.png)

At ten tasks a point the subgoals come out ahead only at the shortest horizon, by one task. At 20
tasks a point the crossover goes away: without subgoals 12, 18 and 19 of 20 at five, ten and twenty
steps; with them 9, 13 and 16. Memory-graph subgoals at a one-second horizon did no better: near 13
with and 13 without, mid 14 against 17, far 12 against 16. Why the essay's subgoals help and these
do not is open.

## Try it

The demo transcript `pusht_planner` builds four boxes: the exact planner running live with goal
sliders (move one and it replans from where the T is), the latent model's training box, the
ensemble planner live with the same sliders, and the measurement. See [agent transcripts](agent_transcripts.md#pusht_planner).

## Where to go next

- [Physics](physics.md) for Field's general rigid-body bridges.
- [Neural Particle Systems](neural_particles.md) and
  [Growing Neural Cellular Automata](growing_nca.md) for other networks trained inside Field.
