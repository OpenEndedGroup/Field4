# Push-T: Planning with a Learned World Model

A round pusher has to shove a T-shaped block across a table until it sits on a goal pose. It can
only push, never pull, and the T has to be turned as well as moved, so getting it there takes a
plan: go round to the far side, push off-centre to turn it, come back and push it straight.

This page plans that by sampling. A planner tries a few hundred short sequences of pusher moves in
its imagination, keeps the best handful, tries again near them, and executes the first move of the
winner. Then it looks at where the T actually went and does it all again. What the planner imagines
with is a toggle: the exact simulation, or a world model it learned from watching random play.

The method follows LeWorldModel (Maes, Le Lidec, Scieur, LeCun and Balestriero,
[arXiv 2603.19312](https://arxiv.org/abs/2603.19312)), and in particular Haddy Alchaer's
explainer of it, [*JEPA world models*](https://haddyalchaer.com/jepa), whose two toggles —
learned against exact physics, and subgoals for long horizons — are the two measurements below.
Everything here is built from the method; the code and numbers are Field's own.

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

## The world model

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

One step out, the imagined T is already 0.017 from the real one, about half the success
tolerance; by five steps it is 0.11 and by twenty 0.22, more than half the length of the far
tasks. The planner figure shows what that does. Every sampled plan keeps the pusher well clear of
the T, and the probe reads every imagined T sliding up onto the goal regardless: the model
predicts motion without contact, and the planner, which picks whatever the model scores best,
picks plans that exploit exactly that error. This is the limit, not the planner's sampling or its
horizon: with the exact simulation in its place, the same planner solves the same task.

The predictor gets the pusher and the move in the frame of the T as last observed, held fixed
through an imagined rollout. Given them in table coordinates, it had to learn the geometry of
contact separately at every place and angle on the table, and on six tasks per tier the planner
solved 1 of 36 episodes; in the observed T's frame it solved 4 of 36.

## Learned against exact, with and without subgoals

`MemoryGraph` finds subgoals in remembered experience, as the essay does: every recorded
exact-planner push is a chain of poses joined by edges of cost 1, any two poses closer than 0.05 are
joined by a jump of cost 3, and the cheapest path from start to goal gives a waypoint every fourth
node. (`subgoals(start, goal)`, a straight line in pose, is the fallback.) `runEpisode` aims the
planner at each waypoint in turn, moving on when it is within three times the tolerance. `pushTBenchmark` runs both planners, with and without subgoals, on the same random
tasks at three distances: near (0.08 and 22°), mid (0.2 and 60°) and far (0.35 and 120°).

```diffstatic_runner {data-lang=kotlin screenshot="assets/pusht_planning/success.png" wait="3.0" capture="box" open-outputs="true" padding="12" timeout="1500" name="pusht-success" alt="A bar chart of success rate for twelve configurations: near, mid and far tasks, each with the exact and learned planners, with and without subgoals. Exact planner: near 0.5 and 0.5, mid 0.83 and 0.33, far 0.83 and 0.5 (without and with subgoals). Learned planner: near 0.17 and 0.17, mid 0.17 and 0, far 0.17 and 0."}
import afield.ai.planning.*

watchdog = 1800 // training, then several minutes of episodes
val model = trainLatentWorldModel()
val memory = MemoryGraph.fromPlannerPlay()
val results = pushTBenchmark(
    mapOf("exact" to PlanningModel.Exact, "learned" to PlanningModel.Learned(model)),
    tasksPerTier = 6,
    graph = memory,
)
showChart(
    Chart(title = "solved within 20 s, 6 tasks per bar", yLabel = "success rate")
        .bars(
            "solved",
            results.map { "${it.tier} ${if (it.model == "exact") "E" else "L"}${if (it.subgoals) "+s" else ""}" },
            results.map { it.rate },
        ),
)
```

![A bar chart of success rate for twelve configurations: near, mid and far tasks, each with the exact and learned planners, with and without subgoals. Exact planner: near 0.5 and 0.5, mid 0.83 and 0.33, far 0.83 and 0.5 (without and with subgoals). Learned planner: near 0.17 and 0.17, mid 0.17 and 0, far 0.17 and 0.](assets/pusht_planning/success.png)

`E` is the exact planner, `L` the learned one, `+s` with memory-graph subgoals. At six tasks a bar the exact planner solves 13 of 18 without subgoals and 8 of 18 with them; the
learned planner solves 3 of 18 without and 1 of 18 with. The learned planner is far behind the
exact one, and the cause is the drift above: it is planning in a model that lets the T move
without being touched.

The first version of the model (random play only, scored by raw latent distance, straight-line
subgoals) at 20 tasks per tier (seed 11):

| tasks (20 each) | exact | exact + subgoals | learned | learned + subgoals |
| --- | --- | --- | --- | --- |
| near: 0.08, 22° | 12 | 12 | 6 | 6 |
| mid: 0.2, 60° | 18 | 17 | 3 | 2 |
| far: 0.35, 120° | 20 | 15 | 2 | 2 |

The exact planner solves 50 of 60. Its failures are the near tasks: when the T is already almost
in place, correcting a few centimetres means going round to the other side of it, which no
two-second plan that starts by pushing can see. That version of the learned planner solved 11 of
60.

Neither kind of subgoal helped on these tasks. Memory-graph subgoals with the exact planner at a
one-second horizon, 20 tasks per tier: near 13 with and 13 without, mid 14 against 17, far 12
against 16. A two-second plan already sees far enough to solve the far tasks outright, and every
waypoint costs the time it takes to settle the T within three times the tolerance on the way.

Subgoals are a fix for a planner that cannot see far enough, so the second measurement shortens
the exact planner's horizon on the far tasks:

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
steps; with them 9, 13 and 16. Shortening the horizon hurts, and straight-line subgoals do not make
up for it. Waypoints that help
have to be ones the pusher can actually reach in order; interpolated poses are not. Planning the
subgoals themselves, in the latent, is the next thing to try.

## Try it

The demo transcript `pusht_planner` builds four boxes: the exact planner running live with goal
sliders (move one and it replans from where the T is), the training box, the learned planner live,
and the measurement. See [agent transcripts](agent_transcripts.md#pusht_planner).

## Where to go next

- [Physics](physics.md) for Field's general rigid-body bridges.
- [Neural Particle Systems](neural_particles.md) and
  [Growing Neural Cellular Automata](growing_nca.md) for other networks trained inside Field.
