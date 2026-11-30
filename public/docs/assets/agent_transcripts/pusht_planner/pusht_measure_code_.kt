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
