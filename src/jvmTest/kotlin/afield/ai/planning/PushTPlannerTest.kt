package afield.ai.planning

import kotlin.math.PI
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertTrue

class PushTPlannerTest {

    /** A pusher driven straight into the bar's face moves the T forward without turning it. */
    @Test
    fun straightPushTranslates() {
        val w = PushT.at(0.5, 0.5, 0.0, 0.5, 0.3)
        repeat(20) { w.step(0.0, 0.02) }
        assertTrue(w.y > 0.55, "T moved forward: y=${w.y}")
        assertTrue(abs(w.angle) < 0.05, "centred push barely turns it: angle=${w.angle}")
        assertTrue(w.pusherClear(-0.005), "pusher stays out of the T")
    }

    /** An off-centre push turns the T, and once the pusher leaves it the T comes to rest. */
    @Test
    fun offCentrePushTurnsAndStops() {
        val w = PushT.at(0.5, 0.5, 0.0, 0.58, 0.3)
        repeat(15) { w.step(0.0, 0.03) }
        assertTrue(abs(w.angle) > 0.1, "off-centre push rotates: angle=${w.angle}")
        repeat(10) { w.step(0.05, -0.05) }
        repeat(20) { w.step(0.0, 0.0) }
        assertTrue(abs(w.state[3]) + abs(w.state[4]) + abs(w.state[5]) < 1e-3, "friction brings the T to rest")
    }

    @Test
    fun subgoalsEndAtTheGoal() {
        val s = subgoals(doubleArrayOf(0.3, 0.3, 0.0), doubleArrayOf(0.6, 0.3, PI))
        assertTrue(s.size >= 5)
        assertTrue(s.last().contentEquals(doubleArrayOf(0.6, 0.3, PI)))
    }

    /** The exact-physics CEM planner solves most mid-distance tasks (18 of 20 in the benchmark). */
    @Test
    fun exactPlannerSolvesMidTasks() {
        val random = Random(3)
        val tasks = List(6) { randomTask(random, 0.2, PI / 3).let { PushTTask(it.first, it.second) } }
        val solved = tasks.count { runEpisode(it, PlanningModel.Exact, useSubgoals = false).success }
        assertTrue(solved >= 4, "exact planner solved $solved of 6 mid tasks")
    }

    /** Training lowers the latent prediction loss, and the regulariser keeps the latent spread out. */
    @Test
    fun worldModelLearnsWithoutCollapse() {
        val losses = ArrayList<Double>()
        val model = trainLatentWorldModel(
            LatentTrainingOptions(episodes = 120, steps = 300, batch = 32, plannerEpisodes = 6, probeSteps = 200, onProgress = { _, p, _ -> losses += p })
        )
        val early = losses.take(20).average()
        val late = losses.takeLast(20).average()
        assertTrue(late < early * 0.5, "prediction loss fell: $early -> $late")
        val a = model.encodeGoal(doubleArrayOf(0.3, 0.3, 0.0))
        val b = model.encodeGoal(doubleArrayOf(0.7, 0.7, 2.0))
        val gap = a.indices.sumOf { (a[it] - b[it]).let { d -> d * d } }
        assertTrue(gap > 0.1, "distinct poses keep distinct latents: $gap")
    }

    /** The scene figure draws the table, goal, T, pusher, and one pusher path per sampled plan. */
    @Test
    fun sceneDrawsTheFan() {
        val w = PushT.at(0.4, 0.4, 0.0, 0.4, 0.22)
        val goal = doubleArrayOf(0.6, 0.6, 1.0)
        val planner = CemPlanner(PlanningModel.Exact, CemOptions(population = 20, iterations = 2, elites = 4))
        planner.act(w, goal, keepFan = true)
        val lines = pushTScene(w, goal, planner, listOf(w.state, w.state))
        // table + goal + trail + (pusher + body) per sampled plan + T + pusher
        assertTrue(lines.size == 3 + 2 * 20 + 2, "got ${lines.size} lines")
    }

    /** Exploration harness, off by default: `-Dpusht.explore=true`. Prints a benchmark. */
    @Test
    fun explore() {
        if (System.getProperty("pusht.explore") != "true" && System.getenv("PUSHT_EXPLORE") != "1") return
        val t0 = System.nanoTime()
        System.getenv("PUSHT_ENSEMBLE")?.let { path ->
            val model = EnsembleDynamics.load(java.io.File(path))
            println("DRIFT ${ensembleDrift(model).joinToString(" ") { "%.4f".format(it) }}")
            if (System.getenv("PUSHT_DIAG_ONLY") == "1") return
            val lambda = System.getenv("PUSHT_LAMBDA_D")?.toDouble() ?: 1.0
            val n = System.getenv("PUSHT_N")?.toInt() ?: 20
            for (r in pushTBenchmark(mapOf("ensemble" to PlanningModel.Ensemble(model, lambda)), tasksPerTier = n, graph = MemoryGraph.fromPlannerPlay()))
                println("RESULT $r")
            println("total ${(System.nanoTime() - t0) / 1e9}s")
            return
        }
        if (System.getenv("PUSHT_DEBUG") == "1") {
            val random = Random(11)
            repeat(6) { k ->
                val (w, g) = randomTask(random, 0.08, PI / 8)
                val e = runEpisode(PushTTask(w, g), PlanningModel.Exact, false, CemOptions(horizon = 15, iterations = 5), maxSteps = 120)
                println("EP $k start=${w.state.toList()} goal=${g.toList()} ok=${e.success}")
                e.path.filterIndexed { i, _ -> i % 10 == 0 }.forEach { s -> println("  T=(%.3f %.3f %.2f) v=(%.3f %.3f %.2f) P=(%.3f %.3f)".format(*s.toTypedArray())) }
            }
            return
        }
        if (System.getenv("PUSHT_EXACT_ONLY") == "1") {
            val o = CemOptions(horizon = System.getenv("PUSHT_H")?.toInt() ?: 8, iterations = System.getenv("PUSHT_IT")?.toInt() ?: 4, population = System.getenv("PUSHT_POP")?.toInt() ?: 96, sigma = System.getenv("PUSHT_SIG")?.toDouble() ?: 0.03)
            val g = if (System.getenv("PUSHT_GRAPH") == "1") MemoryGraph.fromPlannerPlay() else null
            for (r in pushTBenchmark(mapOf("exact" to PlanningModel.Exact), tasksPerTier = System.getenv("PUSHT_N")?.toInt() ?: 10, graph = g, options = o, maxSteps = System.getenv("PUSHT_MAX")?.toInt() ?: 120)) println("RESULT $r")
            println("total ${(System.nanoTime() - t0) / 1e9}s")
            return
        }
        val model = trainLatentWorldModel(LatentTrainingOptions(regularizer = System.getenv("PUSHT_LAMBDA")?.toDouble() ?: 1.0, steps = System.getenv("PUSHT_STEPS")?.toInt() ?: 8000, onProgress = { s, p, r -> if (s % 250 == 0) println("train $s pred=$p reg=$r") }))
        println("trained in ${(System.nanoTime() - t0) / 1e9}s")
        println("DIAG ${worldModelDiagnostics(model)}")
        println("ROLLOUT ${rolloutPoseError(model).joinToString { "%.3f".format(it) }}")
        if (System.getenv("PUSHT_DIAG_ONLY") == "1") return
        val n = System.getenv("PUSHT_N")?.toInt() ?: 10
        val res = pushTBenchmark(if (System.getenv("PUSHT_SKIP_EXACT") == "1") mapOf("learned" to PlanningModel.Learned(model)) else mapOf("exact" to PlanningModel.Exact, "learned" to PlanningModel.Learned(model), "latent" to PlanningModel.Learned(model, useProbe = false)), tasksPerTier = n, graph = MemoryGraph.fromPlannerPlay())
        for (r in res) println("RESULT $r rate=${r.rate}")
        if (System.getenv("PUSHT_SKIP_EXACT") != "1") for (h in listOf(5, 10, 20)) for (r in pushTBenchmark(mapOf("exact" to PlanningModel.Exact), tiers = listOf(defaultTiers.last()), tasksPerTier = n, options = CemOptions(horizon = h))) println("HORIZON $h $r")
        println("total ${(System.nanoTime() - t0) / 1e9}s")
    }
}
