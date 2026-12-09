# Field Document: pusht_planner

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 4 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 3. Push-T, learned ensemble planner (launch, then move the goal)

<!-- field-box id="pusht_learned" index="0" -->

```edn [field-box id="pusht_learned" role="properties"]
{"id" "pusht_learned" "index" 0 "name" "3. Push-T, learned ensemble planner (launch, then move the goal)" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "3. Push-T, learned ensemble planner (launch, then move the goal)" "_tombstone" false "frame" #afield/rect [1340.0 60.0 420.0 70.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pusht_learned_code_.kt" "lines" 51 "characters" 1415 "sha256" "d9fd059b848d7f3b9c0c53b98cf96dfd48a01ab928680675b71ee0760799a371"}]}
```

```kotlin [field-property box="pusht_learned" name="code" path="pusht_learned_code_.kt"]
import afield.ai.planning.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

var gx = 0.62
var gy = 0.6
var ga = 1.2
var changed = true
slider("goal x", 0.15, 0.85, initialValue = gx) {
    gx = it
    changed = true
}
slider("goal y", 0.15, 0.85, initialValue = gy) {
    gy = it
    changed = true
}
slider("goal angle", -3.14, 3.14, initialValue = ga) {
    ga = it
    changed = true
}

// The five-member dynamics ensemble trained in the T's frame (python/pusht_train/train.py).
val model = EnsembleDynamics.bundled()
val world = PushT.at(0.4, 0.38, 0.0, 0.4, 0.2)
val planner = CemPlanner(PlanningModel.Ensemble(model))
val trail = ArrayList<DoubleArray>()

loop {
    val goal = doubleArrayOf(gx, gy, ga)
    if (changed) {
        changed = false
        planner.reset()
        trail.clear()
    }
    val done = PushTTolerance().reached(world, goal)
    if (!done) {
        val a = withContext(Dispatchers.Default) { planner.act(world, goal, keepFan = true) }
        world.step(a[0], a[1])
        trail += world.state.copyOf()
    }
    showPlane(
        pushTScene(world, goal, if (done) null else planner, trail),
        title = if (done) "on target" else "planning with the learned ensemble",
        width = 520,
        height = 520,
        window = Rect(0.0, 0.0, 1.0, 1.0),
        interactive = false,
        yUp = true,
    )
    delay(if (done) 200 else 30)
}
```

## 2. 1. Push-T, exact-physics planner (launch, then move the goal)

<!-- field-box id="pusht_exact" index="1" -->

```edn [field-box id="pusht_exact" role="properties"]
{"id" "pusht_exact" "index" 1 "name" "1. Push-T, exact-physics planner (launch, then move the goal)" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1. Push-T, exact-physics planner (launch, then move the goal)" "_tombstone" false "frame" #afield/rect [60.0 60.0 420.0 70.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pusht_exact_code_.kt" "lines" 63 "characters" 1909 "sha256" "3d3de1c68cb2533978f94e1e2989827b5f4f3e74e22779ea915448422ceb3e3d"}]}
```

```kotlin [field-property box="pusht_exact" name="code" path="pusht_exact_code_.kt"]
import afield.ai.planning.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// The goal pose. Move a slider while it runs and the planner replans from where the T is.
var gx = 0.62
var gy = 0.6
var ga = 1.2
var useSubgoals = false
var changed = true
slider("goal x", 0.15, 0.85, initialValue = gx) {
    gx = it
    changed = true
}
slider("goal y", 0.15, 0.85, initialValue = gy) {
    gy = it
    changed = true
}
slider("goal angle", -3.14, 3.14, initialValue = ga) {
    ga = it
    changed = true
}
checkbox("subgoals", useSubgoals) {
    useSubgoals = it
    changed = true
}

val world = PushT.at(0.4, 0.38, 0.0, 0.4, 0.2)
val planner = CemPlanner(PlanningModel.Exact)
val tolerance = PushTTolerance()
val trail = ArrayList<DoubleArray>()
var waypoints = listOf<DoubleArray>()
var next = 0

loop {
    val goal = doubleArrayOf(gx, gy, ga)
    if (changed) {
        changed = false
        planner.reset()
        trail.clear()
        waypoints = if (useSubgoals) subgoals(world.pose, goal) else listOf(goal)
        next = 0
    }
    val done = tolerance.reached(world, goal)
    if (!done) {
        while (next < waypoints.size - 1 && tolerance.loosened(3.0).reached(world, waypoints[next])) next++
        val target = waypoints[next]
        // a decision is tens of thousands of imagined steps: off the runloop
        val a = withContext(Dispatchers.Default) { planner.act(world, target, keepFan = true) }
        world.step(a[0], a[1])
        trail += world.state.copyOf()
    }
    showPlane(
        pushTScene(world, goal, if (done) null else planner, trail, if (useSubgoals) waypoints else listOf()),
        title = if (done) "on target" else "planning with the exact simulation",
        width = 520,
        height = 520,
        window = Rect(0.0, 0.0, 1.0, 1.0),
        interactive = false,
        yUp = true,
    )
    delay(if (done) 200 else 30)
}
```

## 3. 2. Train the latent world model (run)

<!-- field-box id="pusht_train" index="2" -->

```edn [field-box id="pusht_train" role="properties"]
{"id" "pusht_train" "index" 2 "name" "2. Train the latent world model (run)" "parents" ["root"] "children" ["pusht_measure"] "properties" {"children" #{#afield/box "pusht_measure"} "parents" #{#afield/box "root"} "name" "2. Train the latent world model (run)" "_tombstone" false "frame" #afield/rect [700.0 60.0 420.0 70.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pusht_train_code_.kt" "lines" 29 "characters" 1203 "sha256" "a567eb63cc36a3bb3d94bd5ad28bd9e0f52365b11ee4c5b90f0de88704f601b0"}]}
```

```kotlin [field-property box="pusht_train" name="code" path="pusht_train_code_.kt"]
import afield.ai.planning.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
Random play, then encoder + predictor trained on latent prediction with an
anti-collapse regulariser, on a worker (a minute or two). Boxes 3 and 4 are connected
beneath this one and find `pushT` (the model and the memory graph) from it.
*/
val pushT = PushTModels()
display("main", "training the world model…")
go {
    val losses = ArrayList<Double>()
    pushT.memory = withContext(Dispatchers.Default) { MemoryGraph.fromPlannerPlay() }
    val trained = withContext(Dispatchers.Default) {
        trainLatentWorldModel(LatentTrainingOptions(onProgress = { _, p, _ -> losses += p }))
    }
    val check = withContext(Dispatchers.Default) { worldModelDiagnostics(trained) }
    pushT.model = trained
    showChart(
        Chart(title = "latent prediction loss", xLabel = "training step", yLabel = "loss")
            .line("smoothed", losses.indices.toList(), smooth(losses, 100.0)),
    )
    display(
        "main",
        "trained: latent/pose rank correlation %.2f, 10-step rollout error %.0f%%"
            .format(check.distanceCorrelation, 100 * check.relativeRolloutError),
    )
}
```

## 4. 4. Measure success rates (run after 2)

<!-- field-box id="pusht_measure" index="3" -->

```edn [field-box id="pusht_measure" role="properties"]
{"id" "pusht_measure" "index" 3 "name" "4. Measure success rates (run after 2)" "parents" ["root" "pusht_train"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "pusht_train"} "name" "4. Measure success rates (run after 2)" "_tombstone" false "frame" #afield/rect [1980.0 60.0 420.0 70.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pusht_measure_code_.kt" "lines" 34 "characters" 1247 "sha256" "518d68e79df34e608111acf00872b2ed4b986f9c39c937e5796a534f194c77ab"}]}
```

```kotlin [field-property box="pusht_measure" name="code" path="pusht_measure_code_.kt"]
import afield.ai.planning.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

val pushT = fromContextWithNameOrNull<PushTModels>("pushT") ?: error("connect this box beneath box 2")
val model = pushT.model ?: error("run box 2 first and wait for it to finish training")
val memory = pushT.memory
// A few minutes of episodes, on a worker.
display("main", "running 108 episodes…")
go {
    val results = withContext(Dispatchers.Default) {
        pushTBenchmark(
            mapOf(
                "exact" to PlanningModel.Exact,
                "ensemble" to PlanningModel.Ensemble(EnsembleDynamics.bundled()),
                "latent" to PlanningModel.Learned(model),
            ),
            tasksPerTier = 6,
            graph = memory,
        )
    }
    display(
        "main",
        results.joinToString("<br>") { "${it.tier} ${it.model} subgoals=${it.subgoals}: ${it.successes}/${it.tasks}" },
    )
    showChart(
        Chart(title = "success rate, 6 tasks per tier", yLabel = "solved")
            .bars(
                "solved",
                results.map { "${it.tier} ${it.model.take(1).uppercase()}${if (it.subgoals) "+s" else ""}" },
                results.map { it.rate },
            ),
    )
}
```

