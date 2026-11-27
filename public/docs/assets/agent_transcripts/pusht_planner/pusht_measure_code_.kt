import afield.ai.planning.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

val model = pushTModel ?: error("run box 2 first: it trains the world model")
// A few minutes of episodes, on a worker.
display("main", "running 72 episodes…")
go {
    val results = withContext(Dispatchers.Default) {
        pushTBenchmark(
            mapOf("exact" to PlanningModel.Exact, "learned" to PlanningModel.Learned(model)),
            tasksPerTier = 6,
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
                results.map { "${it.tier} ${if (it.model == "exact") "E" else "L"}${if (it.subgoals) "+s" else ""}" },
                results.map { it.rate },
            ),
    )
}
